package com.confettifolk.preview

import com.confettifolk.preview.ComponentPaths.Component
import com.confettifolk.preview.ComponentPaths.Page
import com.confettifolk.preview.ComponentPaths.Width
import com.intellij.execution.ProgramRunnerUtil
import com.intellij.execution.RunManager
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.icons.AllIcons
import com.intellij.ide.BrowserUtil
import com.intellij.ide.util.PropertiesComponent
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionGroup
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.DumbAwareToggleAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.ui.components.ActionLink
import com.intellij.ui.components.JBLabel
import com.intellij.ui.jcef.JBCefApp
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.util.concurrency.AppExecutorUtil
import com.intellij.util.ui.JBUI
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefLoadHandler
import org.cef.handler.CefLoadHandlerAdapter
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import javax.swing.JPanel

/**
 * The tool window's content: a toolbar, a notice line for problems, and IntelliJ's built-in
 * browser showing what the file open in the editor draws. For a component it shows one example
 * on its own (the fastest page, and the component alone); the Example menu switches example or
 * shows them all. For a page under src/pages it shows that page, asking once for any route
 * parameter (`[eventId]`). The page reloads itself when a file is saved (Vite's hot
 * reload), and the panel saves component files as you type so that happens straight away.
 */
class PreviewPanel(private val project: Project) : SimpleToolWindowPanel(true, true), Disposable {
    private val settings = PropertiesComponent.getInstance(project)
    private val browser: JBCefBrowser? = if (JBCefApp.isSupported()) JBCefBrowser.createBuilder().build() else null
    private val noticeText = JBLabel()
    private val noticeLink = ActionLink("") { noticeAction?.invoke() }
    private var noticeAction: (() -> Unit)? = null
    private val notice = JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(8), JBUI.scale(4))).apply {
        add(noticeText)
        add(noticeLink)
        isVisible = false
    }

    private var component: Component? = null
    /** The page shown, when the open file is a page rather than a component. */
    private var page: Page? = null
    /** The current component's example names, from its preview page. */
    private var examples: List<String> = emptyList()
    /** The example shown for each component (by path): an index, or [ALL] for every example. */
    private val chosen = mutableMapOf<String, Int>()
    private var following = true
    private var loadedUrl: String? = null
    private var waiting: ScheduledFuture<*>? = null
    private val pendingSaves = mutableMapOf<Document, ScheduledFuture<*>>()

    private var baseUrl: String
        get() = settings.getValue(BASE_URL_KEY, DEFAULT_BASE_URL)
        set(value) = settings.setValue(BASE_URL_KEY, value, DEFAULT_BASE_URL)

    private var width: Width
        get() = Width.entries.firstOrNull { it.name == settings.getValue(WIDTH_KEY) } ?: Width.BOTH
        set(value) = settings.setValue(WIDTH_KEY, value.name, Width.BOTH.name)

    private var boxModel: Boolean
        get() = settings.getBoolean(BOX_MODEL_KEY, false)
        set(value) = settings.setValue(BOX_MODEL_KEY, value, false)

    private var saveAsYouType: Boolean
        get() = settings.getBoolean(SAVE_KEY, true)
        set(value) = settings.setValue(SAVE_KEY, value, true)

    private val example: Int
        get() {
            val c = component ?: return ALL
            val index = chosen[c.path] ?: 0
            return if (index == ALL || examples.isEmpty()) index.coerceAtLeast(ALL) else index.coerceIn(0, examples.size - 1)
        }

    /** What to load, or null for a page whose route parameters aren't all set yet. */
    private val url: String?
        get() {
            page?.let { p -> return p.fill { settings.getValue(paramKey(it)) }?.let { baseUrl.trimEnd('/') + it } }
            val c = component
            return if (c == null || example == ALL) ComponentPaths.previewUrl(baseUrl, c, width)
            else ComponentPaths.exampleUrl(baseUrl, c, example)
        }

    init {
        val body = JPanel(BorderLayout())
        body.add(notice, BorderLayout.NORTH)
        if (browser == null) {
            body.add(
                JBLabel("IntelliJ's built-in browser (JCEF) isn't available in this IDE, so there is nothing to show the preview in.").apply {
                    border = JBUI.Borders.empty(12)
                },
                BorderLayout.CENTER,
            )
        } else {
            Disposer.register(this, browser)
            body.add(browser.component, BorderLayout.CENTER)
            browser.jbCefClient.addLoadHandler(object : CefLoadHandlerAdapter() {
                override fun onLoadEnd(cefBrowser: CefBrowser?, frame: CefFrame?, httpStatusCode: Int) {
                    if (frame?.isMain == true) applyBoxModel()
                }

                override fun onLoadError(
                    cefBrowser: CefBrowser?,
                    frame: CefFrame?,
                    errorCode: CefLoadHandler.ErrorCode?,
                    errorText: String?,
                    failedUrl: String?,
                ) {
                    // A cancelled load is just the next one starting; anything else on the page
                    // itself usually means the dev server stopped.
                    if (frame?.isMain == true && errorCode != CefLoadHandler.ErrorCode.ERR_ABORTED) {
                        ApplicationManager.getApplication().invokeLater({ checkServerAndLoad() }, ModalityState.any())
                    }
                }
            }, browser.cefBrowser)
        }
        setContent(body)
        toolbar = createToolbar().component

        project.messageBus.connect(this).subscribe(
            FileEditorManagerListener.FILE_EDITOR_MANAGER,
            object : FileEditorManagerListener {
                override fun selectionChanged(event: FileEditorManagerEvent) {
                    event.newFile?.let { follow(it.path) }
                }
            },
        )
        EditorFactory.getInstance().eventMulticaster.addDocumentListener(
            object : DocumentListener {
                override fun documentChanged(event: DocumentEvent) = saveSoon(event.document)
            },
            this,
        )
        val open = FileEditorManager.getInstance(project).selectedFiles.firstOrNull()
        if (open != null) follow(open.path) else checkServerAndLoad()
    }

    /**
     * Switches to what [filePath] draws: its component, or its page. Any other file (a script,
     * a layout, styles) leaves the panel as it is.
     */
    private fun follow(filePath: String) {
        if (!following) return
        val found = ComponentPaths.componentFor(filePath)
        if (found != null) {
            if (LocalFileSystem.getInstance().findFileByPath(found.examplesFile) == null) {
                component = null
                page = null
                showMessage(
                    "${found.name} has no examples yet",
                    "Add <code>${found.name}.examples.ts</code> next to <code>${found.name}.astro</code> " +
                        "(copy one of the others) and it shows here.",
                )
                return
            }
            if (found == component && page == null && loadedUrl == url) {
                hideNotice()
                return
            }
            component = found
            page = null
            examples = emptyList()
            checkServerAndLoad()
            return
        }
        val foundPage = ComponentPaths.pageFor(filePath) ?: return
        if (foundPage == page && loadedUrl == url) return
        component = null
        page = foundPage
        checkServerAndLoad()
    }

    /** Shows a short message in the browser instead of a page. */
    private fun showMessage(title: String, html: String) {
        hideNotice()
        loadedUrl = null
        browser?.loadHTML(
            """<!doctype html><html><body style="font: 13px/1.5 -apple-system, system-ui, sans-serif;
                color: #6b645a; background: #faf8f3; margin: 0; padding: 24px">
                <p style="font-weight: 600; color: #2b2824; margin: 0 0 6px">$title</p><p style="margin: 0">$html</p>
                </body></html>""",
        )
    }

    /** Asks for the value of each of the current page's route parameters, e.g. an event ID. */
    private fun askForParams(): Boolean {
        val p = page ?: return false
        for (name in p.params) {
            val entered = Messages.showInputDialog(
                project,
                "Value for [$name] in ${p.route}:",
                "Page Parameter",
                null,
                settings.getValue(paramKey(name), ""),
                null,
            ) ?: return false
            settings.setValue(paramKey(name), entered.trim())
        }
        return true
    }

    private fun paramKey(name: String) = "$PARAM_KEY_PREFIX$name"

    /**
     * Loads the preview, or explains that the dev server isn't running. Also reads the
     * component's example names for the Example menu.
     */
    private fun checkServerAndLoad(force: Boolean = false) {
        val base = baseUrl
        val c = component
        val p = page
        if (p != null && url == null) {
            val names = p.params.joinToString(", ") { "[$it]" }
            showMessage("${p.route} needs a value for $names", "Choose one with the link above, for example an event ID from the test bench.")
            showNotice("This page needs $names.", "Set ${p.params.joinToString(", ")}…") {
                if (askForParams()) checkServerAndLoad(force = true)
            }
            return
        }
        ApplicationManager.getApplication().executeOnPooledThread {
            val up = DevServer.isUp(base)
            val names = if (up && c != null) {
                DevServer.get(base, "/admin/components/${c.path}?panel")?.let { ComponentPaths.exampleNames(it, c) }
            } else {
                null
            }
            ApplicationManager.getApplication().invokeLater({
                if (project.isDisposed || c != component || p != page) return@invokeLater
                if (!up) {
                    loadedUrl = null
                    showServerDown()
                    return@invokeLater
                }
                if (names != null) examples = names
                hideNotice()
                val target = url ?: return@invokeLater
                if (force || loadedUrl != target) {
                    browser?.loadURL(target)
                    loadedUrl = target
                }
            }, ModalityState.any())
        }
    }

    /**
     * Installs the box model overlay in the page (it is safe to run again) and turns it on or
     * off to match the toolbar toggle.
     */
    private fun applyBoxModel() {
        val b = browser ?: return
        b.cefBrowser.executeJavaScript("$BOX_MODEL_SCRIPT\n;window.__astroBoxModel.set($boxModel);", b.cefBrowser.url, 0)
    }

    /** Saves [document] a moment after typing stops, if it is part of the site's source. */
    private fun saveSoon(document: Document) {
        if (!saveAsYouType) return
        val file = FileDocumentManager.getInstance().getFile(document) ?: return
        if (!file.path.replace('\\', '/').contains("/src/")) return
        if (project.basePath?.let { file.path.startsWith(it) } != true) return
        pendingSaves.remove(document)?.cancel(false)
        pendingSaves[document] = AppExecutorUtil.getAppScheduledExecutorService().schedule({
            ApplicationManager.getApplication().invokeLater({
                pendingSaves.remove(document)
                if (!project.isDisposed) FileDocumentManager.getInstance().saveDocumentAsIs(document)
            }, ModalityState.nonModal())
        }, SAVE_DELAY_MS, TimeUnit.MILLISECONDS)
    }

    private fun showServerDown() {
        showNotice("The dev server isn't running at $baseUrl.", "Start Dev server") { startDevServer() }
    }

    /** Runs the "Dev server" run configuration that invites_web commits, then waits for it. */
    private fun startDevServer() {
        val config = RunManager.getInstance(project).allSettings.firstOrNull { it.name == DEV_SERVER_CONFIG }
        if (config == null) {
            showNotice(
                "No \"$DEV_SERVER_CONFIG\" run configuration here: run npm run dev in invites_web (or docker compose up in invites_infra).",
                "Try again",
            ) { checkServerAndLoad() }
            return
        }
        ProgramRunnerUtil.executeConfiguration(config, DefaultRunExecutor.getRunExecutorInstance())
        showNotice("Starting the dev server…", null, null)
        waitForServer()
    }

    /** Checks once a second for up to a minute, then loads the page. */
    private fun waitForServer() {
        waiting?.cancel(false)
        var tries = 0
        val base = baseUrl
        waiting = AppExecutorUtil.getAppScheduledExecutorService().scheduleWithFixedDelay({
            tries++
            if (DevServer.isUp(base) || tries >= 60) {
                waiting?.cancel(false)
                ApplicationManager.getApplication().invokeLater({
                    if (!project.isDisposed) checkServerAndLoad(force = true)
                }, ModalityState.any())
            }
        }, 1, 1, TimeUnit.SECONDS)
    }

    private fun showNotice(text: String, linkText: String?, action: (() -> Unit)?) {
        noticeText.text = text
        noticeLink.text = linkText ?: ""
        noticeLink.isVisible = linkText != null
        noticeAction = action
        notice.isVisible = true
    }

    private fun hideNotice() {
        notice.isVisible = false
    }

    private fun choose(index: Int) {
        component?.let { chosen[it.path] = index }
        checkServerAndLoad()
    }

    /** The Example menu: each example of the current component alone, or all of them. */
    private inner class ExampleMenu : ActionGroup("Example", "Show one example, or all of them", AllIcons.Actions.PreviewDetails) {
        init {
            isPopup = true
        }

        override fun getChildren(e: AnActionEvent?): Array<AnAction> {
            val choices = examples.mapIndexed { i, name -> ExampleChoice(name, i) } + ExampleChoice("All examples", ALL)
            return choices.toTypedArray()
        }

        override fun update(e: AnActionEvent) {
            e.presentation.isEnabled = component != null && page == null
        }

        override fun getActionUpdateThread() = ActionUpdateThread.EDT
    }

    private inner class ExampleChoice(name: String, private val index: Int) : DumbAwareToggleAction(name) {
        override fun isSelected(e: AnActionEvent) = example == index
        override fun setSelected(e: AnActionEvent, state: Boolean) = choose(index)
        override fun getActionUpdateThread() = ActionUpdateThread.EDT
    }

    private fun createToolbar() = ActionManager.getInstance().createActionToolbar(
        "AstroPreview",
        DefaultActionGroup(
            object : DumbAwareToggleAction("Follow Editor", "Show the component open in the editor", AllIcons.General.Locate) {
                override fun isSelected(e: AnActionEvent) = following
                override fun setSelected(e: AnActionEvent, state: Boolean) {
                    following = state
                    if (state) FileEditorManager.getInstance(project).selectedFiles.firstOrNull()?.let { follow(it.path) }
                }
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
            },
            ExampleMenu(),
            DefaultActionGroup("Width (All Examples)", true).apply {
                templatePresentation.icon = AllIcons.Actions.PreviewDetailsVertically
                templatePresentation.description = "With all examples showing: phone, desktop or both"
                for (option in Width.entries) {
                    add(object : DumbAwareToggleAction(option.label) {
                        override fun isSelected(e: AnActionEvent) = width == option
                        override fun setSelected(e: AnActionEvent, state: Boolean) {
                            width = option
                            checkServerAndLoad()
                        }
                        override fun getActionUpdateThread() = ActionUpdateThread.EDT
                    })
                }
            },
            object : DumbAwareToggleAction(
                "Open Examples Beside",
                "Opening a component's .astro file also opens its .examples.ts in the split to the right",
                AllIcons.Actions.SplitVertically,
            ) {
                override fun isSelected(e: AnActionEvent) = ExamplesBeside.isAutomatic(project)
                override fun setSelected(e: AnActionEvent, state: Boolean) = ExamplesBeside.setAutomatic(project, state)
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
            },
            object : DumbAwareToggleAction(
                "Box Model",
                "Hover an element to see its margin, border and padding, as in Chrome's inspector",
                AllIcons.Graph.Grid,
            ) {
                override fun isSelected(e: AnActionEvent) = boxModel
                override fun setSelected(e: AnActionEvent, state: Boolean) {
                    boxModel = state
                    applyBoxModel()
                }
                override fun update(e: AnActionEvent) {
                    super.update(e)
                    e.presentation.isEnabled = browser != null
                }
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
            },
            object : DumbAwareToggleAction(
                "Save as You Type",
                "Save files under src/ as you type, so the preview updates without waiting for IntelliJ to save",
                AllIcons.Actions.MenuSaveall,
            ) {
                override fun isSelected(e: AnActionEvent) = saveAsYouType
                override fun setSelected(e: AnActionEvent, state: Boolean) {
                    saveAsYouType = state
                }
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
            },
            object : DumbAwareAction("Page Parameters…", "Values for the page's [params], such as the event ID", AllIcons.Actions.Edit) {
                override fun actionPerformed(e: AnActionEvent) {
                    if (askForParams()) checkServerAndLoad(force = true)
                }
                override fun update(e: AnActionEvent) {
                    e.presentation.isEnabled = page?.params?.isNotEmpty() == true
                }
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
            },
            object : DumbAwareAction("Reload", "Load the preview again", AllIcons.Actions.Refresh) {
                override fun actionPerformed(e: AnActionEvent) = checkServerAndLoad(force = true)
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
            },
            object : DumbAwareAction("Open in Browser", "Open this preview in your browser", AllIcons.General.Web) {
                override fun actionPerformed(e: AnActionEvent) {
                    url?.let { BrowserUtil.browse(it) }
                }
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
            },
            object : DumbAwareAction("Developer Tools", "Inspect the preview's HTML and CSS", AllIcons.Actions.StartDebugger) {
                override fun actionPerformed(e: AnActionEvent) {
                    browser?.openDevtools()
                }
                override fun update(e: AnActionEvent) {
                    e.presentation.isEnabled = browser != null
                }
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
            },
            object : DumbAwareAction("Dev Server Address…", "Where the Astro dev server runs", AllIcons.General.Settings) {
                override fun actionPerformed(e: AnActionEvent) {
                    val entered = Messages.showInputDialog(
                        project,
                        "Address of the Astro dev server (npm run dev in invites_web):",
                        "Dev Server Address",
                        null,
                        baseUrl,
                        null,
                    ) ?: return
                    baseUrl = entered.trim().ifEmpty { DEFAULT_BASE_URL }
                    checkServerAndLoad(force = true)
                }
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
            },
        ),
        true,
    ).also { it.targetComponent = this }

    override fun dispose() {
        waiting?.cancel(false)
        pendingSaves.values.forEach { it.cancel(false) }
        pendingSaves.clear()
    }

    private companion object {
        const val ALL = -1
        const val SAVE_DELAY_MS = 300L
        const val DEFAULT_BASE_URL = "http://localhost:8788"
        const val DEV_SERVER_CONFIG = "Dev server"
        const val BASE_URL_KEY = "astroPreview.baseUrl"
        const val WIDTH_KEY = "astroPreview.width"
        const val SAVE_KEY = "astroPreview.saveAsYouType"
        const val PARAM_KEY_PREFIX = "astroPreview.param."
        const val BOX_MODEL_KEY = "astroPreview.boxModel"
        val BOX_MODEL_SCRIPT: String by lazy {
            checkNotNull(PreviewPanel::class.java.getResource("/astro-preview/box-model.js")) { "box-model.js missing" }.readText()
        }
    }
}
