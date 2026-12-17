package com.confettifolk.preview

import com.intellij.ide.util.PropertiesComponent
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.fileEditor.ex.FileEditorManagerEx
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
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

    /** Shows [examples] in another editor split, making a vertical one if there is only one. */
    fun open(project: Project, examples: VirtualFile) {
        val manager = FileEditorManagerEx.getInstanceEx(project)
        val current = manager.currentWindow ?: return
        // Already showing in another split: just bring its tab forward there.
        val showing = manager.windows.firstOrNull { it != current && it.isFileOpen(examples) }
        val other = showing ?: manager.windows.firstOrNull { it != current }
        if (other != null) {
            // Open it there by making that split current for a moment (public API only), then
            // hand "current" back to the .astro's split; the keyboard focus never moves.
            manager.currentWindow = other
            try {
                manager.openFile(examples, false, true)
            } finally {
                manager.currentWindow = current
            }
            return
        }
        current.split(SwingConstants.HORIZONTAL, true, examples, false)
    }
}

/** Opens the examples beside a component whenever a component's `.astro` file is selected. */
class ExamplesBesideListener(private val project: Project) : FileEditorManagerListener {
    override fun selectionChanged(event: FileEditorManagerEvent) {
        val astro = event.newFile ?: return
        if (!ExamplesBeside.isAutomatic(project)) return
        val examples = ExamplesBeside.examplesFor(astro) ?: return
        // After this selection change has finished, never inside it.
        ApplicationManager.getApplication().invokeLater({
            if (project.isDisposed) return@invokeLater
            if (FileEditorManager.getInstance(project).selectedFiles.firstOrNull() != astro) return@invokeLater
            ExamplesBeside.open(project, examples)
        }, project.disposed)
    }
}

/** Editor action: open this component's examples beside it now (Tools menu, editor menu). */
class OpenExamplesBesideAction : DumbAwareAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE) ?: return
        ExamplesBeside.examplesFor(file)?.let { ExamplesBeside.open(project, it) }
    }

    override fun update(e: AnActionEvent) {
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE)
        e.presentation.isEnabledAndVisible = e.project != null && file != null && ExamplesBeside.examplesFor(file) != null
    }

    override fun getActionUpdateThread() = ActionUpdateThread.BGT
}
