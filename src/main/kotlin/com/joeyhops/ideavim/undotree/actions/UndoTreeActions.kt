package com.joeyhops.ideavim.undotree.actions

import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.wm.ToolWindowManager
import com.joeyhops.ideavim.undotree.UndoTreeService
import com.joeyhops.ideavim.undotree.ui.UndoTreePanel
import com.joeyhops.ideavim.undotree.ui.getUndoTreePanel

// ────────────────────────────────────────────────────────────────────────────
// Toggle the UndoTree panel
// ────────────────────────────────────────────────────────────────────────────

class ToggleUndoTreeAction : AnAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val tw = ToolWindowManager.getInstance(project).getToolWindow("UndoTree") ?: return
        if (tw.isVisible) tw.hide() else { tw.show(); tw.activate(null) }
    }
    override fun getActionUpdateThread() = ActionUpdateThread.BGT
}

// ────────────────────────────────────────────────────────────────────────────
// Navigate nodes in the panel (j / k equivalents for the Swing panel)
// ────────────────────────────────────────────────────────────────────────────

sealed class NavigateNodeAction : AnAction() {

    override fun getActionUpdateThread() = ActionUpdateThread.BGT

    protected fun panel(e: AnActionEvent): UndoTreePanel? =
        e.project?.let { getUndoTreePanel(it) }

    class Up : NavigateNodeAction() {
        override fun actionPerformed(e: AnActionEvent) = panel(e)?.moveSelectionUp() ?: Unit
    }

    class Down : NavigateNodeAction() {
        override fun actionPerformed(e: AnActionEvent) = panel(e)?.moveSelectionDown() ?: Unit
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Restore the editor to the selected node's state
// ────────────────────────────────────────────────────────────────────────────

class RestoreNodeAction : AnAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val service = project.getService(UndoTreeService::class.java)
        val file    = service.activeFile ?: return
        val panel   = getUndoTreePanel(project) ?: return
        val target  = panel.selectedNode ?: return

        service.jumpTo(file, target)
    }

    override fun update(e: AnActionEvent) {
        val project = e.project ?: run { e.presentation.isEnabled = false; return }
        val panel   = getUndoTreePanel(project)
        val service = project.getService(UndoTreeService::class.java)
        // Only enable if the selected node is different from where we currently are
        e.presentation.isEnabled = panel?.selectedNode != null
                && panel.selectedNode != service.activeTree?.current
    }

    override fun getActionUpdateThread() = ActionUpdateThread.BGT
}