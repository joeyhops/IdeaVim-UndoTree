package com.joeyhops.ideavim.undotree.ui

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.*
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.content.ContentFactory
import com.intellij.util.ui.JBUI
import com.joeyhops.ideavim.undotree.UndoTreeService
import java.awt.BorderLayout
import java.awt.EventQueue
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.SwingConstants
import javax.swing.SwingUtilities

class UndoTreeToolWindowFactory : ToolWindowFactory {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val treePanel = UndoTreePanel()
        val service   = project.getService(UndoTreeService::class.java)

        treePanel.onRestoreRequested = { node ->
            service.activeFile?.let { service.jumpTo(it, node) }
        }

        service.activeTree?.let { treePanel.setTree(it) }

        // Register before building the content so any immediate refresh lands
        undoTreePanelInstances[project] = treePanel

        val toolbar = buildToolbar(project, treePanel, service)

        val scroll = JBScrollPane(treePanel).apply {
            border = JBUI.Borders.empty()
            background = JBColor.background()
            verticalScrollBarPolicy   = JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED
            horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED
        }

        val statusLabel = JLabel("  No file open", SwingConstants.LEFT).apply {
            font       = JBUI.Fonts.smallFont()
            foreground = JBColor.GRAY
            border     = JBUI.Borders.empty(2, 6)
        }

        val root = JPanel(BorderLayout()).apply {
            add(toolbar.component, BorderLayout.NORTH)
            add(scroll,            BorderLayout.CENTER)
            add(statusLabel,       BorderLayout.SOUTH)
        }

        // ── This was the missing line that caused the blank panel ──────────
        val content = ContentFactory.getInstance().createContent(root, "", false)
        toolWindow.contentManager.addContent(content)
    }

    private fun buildToolbar(
        project: Project,
        treePanel: UndoTreePanel,
        service: UndoTreeService,
    ): ActionToolbar {
        val group = DefaultActionGroup().apply {

            add(object : AnAction("Undo", "Step backwards in undo tree", AllIcons.Actions.Undo) {
                override fun actionPerformed(e: AnActionEvent) {
                    service.activeFile?.let { service.undo(it) }
                }
                override fun update(e: AnActionEvent) {
                    e.presentation.isEnabled = service.activeTree?.current?.parent != null
                }
                override fun getActionUpdateThread() = ActionUpdateThread.BGT
            })

            add(object : AnAction("Redo", "Step forwards in undo tree", AllIcons.Actions.Redo) {
                override fun actionPerformed(e: AnActionEvent) {
                    service.activeFile?.let { service.redo(it) }
                }
                override fun update(e: AnActionEvent) {
                    e.presentation.isEnabled = service.activeTree?.current?.primaryChild != null
                }
                override fun getActionUpdateThread() = ActionUpdateThread.BGT
            })

            addSeparator()

            add(object : AnAction("Save Undo File", "Persist .un~ to disk now", AllIcons.Actions.MenuSaveall) {
                override fun actionPerformed(e: AnActionEvent) {
                    service.activeFile?.let { service.saveToDisk(it) }
                }
                override fun getActionUpdateThread() = ActionUpdateThread.BGT
            })

            add(object : AnAction("Refresh", "Redraw the tree", AllIcons.Actions.Refresh) {
                override fun actionPerformed(e: AnActionEvent) {
                    service.activeTree?.let { treePanel.setTree(it) }
                }
                override fun getActionUpdateThread() = ActionUpdateThread.BGT
            })
        }

        return ActionManager.getInstance()
            .createActionToolbar("UndoTree", group, true)
            .apply { targetComponent = treePanel }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Top-level registry
// ─────────────────────────────────────────────────────────────────────────────

private val undoTreePanelInstances = mutableMapOf<Project, UndoTreePanel?>()

fun refreshUndoTreePanel(project: Project) {
    val panel   = undoTreePanelInstances[project] ?: return
    val service = project.getService(UndoTreeService::class.java)
    val tree    = service.activeTree ?: return
    if (EventQueue.isDispatchThread()) {
        panel.setTree(tree)
    } else {
        SwingUtilities.invokeLater { panel.setTree(tree) }
    }
}

fun getUndoTreePanel(project: Project): UndoTreePanel? = undoTreePanelInstances[project]