package com.joeyhops.ideavim.undotree.ideavim

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.wm.ToolWindowManager
import com.joeyhops.ideavim.undotree.UndoTreeService
import com.joeyhops.ideavim.undotree.ui.getUndoTreePanel
import com.maddyhome.idea.vim.VimPlugin
import com.maddyhome.idea.vim.VimPlugin.getKey
import com.maddyhome.idea.vim.command.MappingMode
import com.maddyhome.idea.vim.extension.VimExtension
import com.maddyhome.idea.vim.extension.VimExtensionFacade
import com.maddyhome.idea.vim.extension.VimExtensionHandler
import com.maddyhome.idea.vim.api.ExecutionContext
import com.maddyhome.idea.vim.api.VimEditor
import com.maddyhome.idea.vim.api.VimInjector
import com.maddyhome.idea.vim.api.injector
import com.maddyhome.idea.vim.command.OperatorArguments
import com.maddyhome.idea.vim.common.CommandAliasHandler
import com.maddyhome.idea.vim.ex.*
import com.maddyhome.idea.vim.ex.ranges.Range
import com.maddyhome.idea.vim.extension.ExtensionHandler
import com.maddyhome.idea.vim.newapi.ij

class UndoTreeVimExtension : VimExtension {
    override fun getName(): String = "UndoTree"

    override fun init() {
        VimExtensionFacade.addCommand("UndoTreeToggle", ToggleCommandAliasHandler())
        VimExtensionFacade.addCommand("UndoTreeFocus", FocusCommandAliasHandler())
        VimExtensionFacade.addCommand("UndoTreeHide", HideCommandAliasHandler())

        val plugUndoTreeKeys = injector.parser.parseKeys("<Plug>(UndoTreeToggle)")
        getKey().putKeyMapping(
            MappingMode.N,
            plugUndoTreeKeys,
            owner,
            ToggleHandler(),
            false
        )
    }

    private class ToggleHandler : ExtensionHandler {
        override fun execute(editor: VimEditor, context: ExecutionContext, operatorArguments: OperatorArguments) {
           val project = editor.ij.project ?: return
            ApplicationManager.getApplication().invokeLater {
                val tw = ToolWindowManager.getInstance(project).getToolWindow("UndoTree") ?: return@invokeLater
                if (tw.isVisible) tw.hide() else { tw.show(); tw.activate(null) }
            }
        }
    }

    private class ToggleCommandAliasHandler : CommandAliasHandler {
        override fun execute(command: String, range: Range, editor: VimEditor, context: ExecutionContext) {
            val project = editor.ij.project ?: return
            ApplicationManager.getApplication().invokeLater {
                val tw = ToolWindowManager.getInstance(project).getToolWindow("UndoTree") ?: return@invokeLater
                if (tw.isVisible) tw.hide() else { tw.show(); tw.activate(null) }
            }
        }
    }

    private class FocusCommandAliasHandler : CommandAliasHandler {
        override fun execute(command: String, range: Range, editor: VimEditor, context: ExecutionContext) {
            val project = editor.ij.project ?: return
            ApplicationManager.getApplication().invokeLater {
                val tw = ToolWindowManager.getInstance(project).getToolWindow("UndoTree") ?: return@invokeLater
                tw.show()
                tw.activate(null)

                getUndoTreePanel(project)?.requestFocus()
            }
        }
    }

    private class HideCommandAliasHandler : CommandAliasHandler {
        override fun execute(command: String, range: Range, editor: VimEditor, context: ExecutionContext) {
            val project = editor.ij.project ?: return
            ApplicationManager.getApplication().invokeLater {
                val tw = ToolWindowManager.getInstance(project).getToolWindow("UndoTree")?.hide()
            }
        }
    }
}

class UndoTreeStartupActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
       val service = project.getService(UndoTreeService::class.java)
        com.intellij.openapi.fileEditor.FileEditorManager
            .getInstance(project)
            .openFiles
            .forEach { vf ->
                service.onFileFocused(vf)
            }
    }
}