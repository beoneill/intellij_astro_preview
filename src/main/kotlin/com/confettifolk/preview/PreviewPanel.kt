package com.confettifolk.preview

import com.confettifolk.preview.ComponentPaths.Component
import com.confettifolk.preview.ComponentPaths.Width
import com.intellij.execution.ProgramRunnerUtil
import com.intellij.execution.RunManager
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.icons.AllIcons
import com.intellij.ide.BrowserUtil
import com.intellij.ide.util.PropertiesComponent
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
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
 * browser showing the dev server's preview of the component open in the editor. The page
 * reloads itself when a file is saved (Vite's hot reload), so the panel only changes page when
 * you switch to another component.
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
    private var following = true
    private var loadedUrl: String? = null
    private var waiting: ScheduledFuture<*>? = null

    private var baseUrl: String
        get() = settings.getValue(BASE_URL_KEY, DEFAULT_BASE_URL)
        set(value) = settings.setValue(BASE_URL_KEY, value, DEFAULT_BASE_URL)

    private var width: Width
        get() = Width.entries.firstOrNull { it.name == settings.getValue(WIDTH_KEY) } ?: Width.BOTH
        set(value) = settings.setValue(WIDTH_KEY, value.name, Width.BOTH.name)

    private val url: String get() = ComponentPaths.previewUrl(baseUrl, component, width)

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
        FileEditorManager.getInstance(project).selectedFiles.firstOrNull()?.let { component = componentWithExamples(it.path) }
        checkServerAndLoad()
    }

    /** Switches to the component [filePath] belongs to, if it has examples to show. */
    private fun follow(filePath: String) {
        if (!following) return
        val found = ComponentPaths.componentFor(filePath) ?: return
        if (componentWithExamples(filePath) == null) {
            showNotice("${found.name} has no ${found.name}.examples.ts yet, so there's nothing to preview.", null, null)
            return
        }
        if (found == component && loadedUrl == url) {
            hideNotice()
            return
        }
        component = found
        checkServerAndLoad()
    }

    private fun componentWithExamples(filePath: String): Component? {
        val found = ComponentPaths.componentFor(filePath) ?: return null
        return found.takeIf { LocalFileSystem.getInstance().findFileByPath(it.examplesFile) != null }
    }

    /** Loads the preview, or explains that the dev server isn't running. */
    private fun checkServerAndLoad(force: Boolean = false) {
        val target = url
        val base = baseUrl
        ApplicationManager.getApplication().executeOnPooledThread {
            val up = DevServer.isUp(base)
            ApplicationManager.getApplication().invokeLater({
                if (project.isDisposed) return@invokeLater
                if (up) {
                    hideNotice()
                    if (force || loadedUrl != target) {
                        browser?.loadURL(target)
                        loadedUrl = target
                    }
                } else {
                    loadedUrl = null
                    showServerDown()
                }
            }, ModalityState.any())
        }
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
            val up = DevServer.isUp(base)
            if (up || tries >= 60) {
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
            DefaultActionGroup("Width", true).apply {
                templatePresentation.icon = AllIcons.Actions.PreviewDetails
                templatePresentation.description = "Phone, desktop or both"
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
            object : DumbAwareAction("Reload", "Load the preview again", AllIcons.Actions.Refresh) {
                override fun actionPerformed(e: AnActionEvent) = checkServerAndLoad(force = true)
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
            },
            object : DumbAwareAction("Open in Browser", "Open this preview in your browser", AllIcons.General.Web) {
                override fun actionPerformed(e: AnActionEvent) = BrowserUtil.browse(url)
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
    }

    private companion object {
        const val DEFAULT_BASE_URL = "http://localhost:8788"
        const val DEV_SERVER_CONFIG = "Dev server"
        const val BASE_URL_KEY = "astroPreview.baseUrl"
        const val WIDTH_KEY = "astroPreview.width"
    }
}
