package com.confettifolk.preview

import com.intellij.ide.util.PropertiesComponent
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.fileEditor.ex.FileEditorManagerEx
import com.intellij.openapi.fileEditor.impl.EditorWindow
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import javax.swing.JComponent
import javax.swing.SwingConstants

/**
 * Opens a component's `Name.examples.ts` in the editor split to the right of its `Name.astro`.
 * The `.astro` file keeps the focus; an existing split is reused rather than adding another.
 */
object ExamplesBeside {
    private const val KEY = "astroPreview.examplesBeside"

    /** Whether opening a component opens its examples beside it (on unless turned off). */
    fun isAutomatic(project: Project) = PropertiesComponent.getInstance(project).getBoolean(KEY, true)

    fun setAutomatic(project: Project, on: Boolean) =
        PropertiesComponent.getInstance(project).setValue(KEY, on, true)

    /** The examples file for [astro], when it is a component's `.astro` file and has one. */
    fun examplesFor(astro: VirtualFile): VirtualFile? {
        if (astro.extension != "astro") return null
        val component = ComponentPaths.componentFor(astro.path) ?: return null
        return LocalFileSystem.getInstance().findFileByPath(component.examplesFile)
    }

    /**
     * Shows [examples] in the editor split to the right of [astro]'s split: the one beside it
     * if there is one, otherwise a new vertical split. Leaves it alone if it is already open in
     * any split (unless [force]), and never moves the keyboard focus.
     */
    fun open(project: Project, astro: VirtualFile, examples: VirtualFile, force: Boolean = false) {
        val manager = FileEditorManagerEx.getInstanceEx(project)
        if (!force && manager.windows.any { it.isFileOpen(examples) }) return
        val home = manager.windows.firstOrNull { it.isFileOpen(astro) && it.selectedFile == astro }
            ?: manager.currentWindow
            ?: return
        val right = rightOf(home, manager.windows.toList())
        if (right == null) {
            home.split(SwingConstants.HORIZONTAL, true, examples, false)
            return
        }
        // Open it there by making that split current for a moment (public API only), then hand
        // "current" straight back; the keyboard focus never moves.
        val before = manager.currentWindow
        manager.currentWindow = right
        try {
            manager.openFile(examples, false, true)
        } finally {
            manager.currentWindow = before
        }
    }

    /** The split whose left edge is nearest the right edge of [home], at the same height. */
    private fun rightOf(home: EditorWindow, windows: List<EditorWindow>): EditorWindow? {
        val a = shown(home) ?: return null
        val at = a.locationOnScreen
        val edge = at.x + a.width
        return windows.filter { it != home }
            .mapNotNull { w -> shown(w)?.let { w to it } }
            .filter { (_, c) ->
                val p = c.locationOnScreen
                p.x >= edge - 4 && p.y < at.y + a.height && p.y + c.height > at.y
            }
            .minByOrNull { (_, c) -> c.locationOnScreen.x }
            ?.first
    }

    /** The on-screen component of the tab selected in [window], if it is showing. */
    private fun shown(window: EditorWindow): JComponent? =
        window.selectedComposite?.component?.takeIf { it.isShowing }
}

/**
 * Opens the examples beside a component when its `.astro` file is opened. Only on opening, not
 * on every tab switch, so moving between open files never moves other files around.
 */
class ExamplesBesideListener(private val project: Project) : FileEditorManagerListener {
    override fun fileOpened(source: FileEditorManager, file: VirtualFile) {
        if (!ExamplesBeside.isAutomatic(project)) return
        val examples = ExamplesBeside.examplesFor(file) ?: return
        // After IntelliJ has finished opening it (and any click that opened it), never inside.
        ApplicationManager.getApplication().invokeLater({
            if (!project.isDisposed && source.isFileOpen(file)) ExamplesBeside.open(project, file, examples)
        }, project.disposed)
    }
}

/** Editor action: open this component's examples beside it now (Tools menu, editor menu). */
class OpenExamplesBesideAction : DumbAwareAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE) ?: return
        ExamplesBeside.examplesFor(file)?.let { ExamplesBeside.open(project, file, it, force = true) }
    }

    override fun update(e: AnActionEvent) {
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE)
        e.presentation.isEnabledAndVisible = e.project != null && file != null && ExamplesBeside.examplesFor(file) != null
    }

    override fun getActionUpdateThread() = ActionUpdateThread.BGT
}
