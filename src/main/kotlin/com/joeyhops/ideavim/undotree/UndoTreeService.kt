package com.joeyhops.ideavim.undotree

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.util.messages.MessageBusConnection
import com.joeyhops.ideavim.undotree.model.UndoEntry
import com.joeyhops.ideavim.undotree.model.UndoNode
import com.joeyhops.ideavim.undotree.model.UndoTree
import com.joeyhops.ideavim.undotree.persistence.VimUndoFileParser
import com.joeyhops.ideavim.undotree.persistence.VimUndoFileWriter
import com.joeyhops.ideavim.undotree.tracking.DocumentChangeTracker
import com.joeyhops.ideavim.undotree.ui.UndoTreeToolWindowFactory
import com.joeyhops.ideavim.undotree.ui.refreshUndoTreePanel
import java.io.File

@Service(Service.Level.PROJECT)
class UndoTreeService(private val project: Project) {
    private val log = logger<UndoTreeService>();

    private val trees = mutableMapOf<String, UndoTree>()

    private val trackers = mutableMapOf<String, DocumentChangeTracker>()

    var activeFile: VirtualFile? = null
        private set

    val activeTree: UndoTree? get() = activeFile?.let { treeFor(it) }

    init {
        subscribeToEditorEvents()
    }
    private fun subscribeToEditorEvents() {
        val conn: MessageBusConnection = project.messageBus.connect()

        conn.subscribe(FileEditorManagerListener.FILE_EDITOR_MANAGER, object: FileEditorManagerListener {
            override fun fileOpened(source: com.intellij.openapi.fileEditor.FileEditorManager, file: VirtualFile) {
                val document = FileDocumentManager.getInstance().getDocument(file) ?: return
                onFileOpened(file, document)
            }

            override fun fileClosed(source: com.intellij.openapi.fileEditor.FileEditorManager, file: VirtualFile) {
                onFileClosed(file)
            }
            override fun selectionChanged(event: FileEditorManagerEvent) {
               val file = event.newFile
               if (file != null) onFileFocused(file)
            }
        })
    }

    fun onFileFocused(file: VirtualFile) {
        activeFile = file
        ensureTracking(file)
        notifyPanelTreeChanged()
    }

    fun onFileOpened(file: VirtualFile, document: Document) {
        ensureTracking(file)
        loadFromDisk(file)
    }

    fun onFileClosed(file: VirtualFile) {
        val path = file.canonicalPath ?: return
        trackers.remove(path)?.detach()
        if (activeFile == file) activeFile = null
    }

    private fun ensureTracking(file: VirtualFile, doc: Document? = null) {
        val path = file.canonicalPath ?: return
        if (path in trackers) return

        val document = doc ?: ReadAction.compute<Document?, Throwable> { FileDocumentManager.getInstance().getDocument(file) } ?: return
        val tracker = DocumentChangeTracker(project, document, this)
        trackers[path] = tracker
        tracker.attach()

        if (path !in trees) trees[path] = UndoTree()
    }

    fun recordChange(file: VirtualFile, entries: List<UndoEntry>) {
        val tree = treeFor(file)
        tree.recordChange(entries)
        notifyPanelTreeChanged()
        saveToBackground(file)
    }

    fun undo(file: VirtualFile): UndoNode? {
        val tree = treeFor(file)
        val node = tree.undo() ?: return null
        applyNode(file, node, replay = false)
        notifyPanelTreeChanged()
        return node
    }

    fun redo(file: VirtualFile): UndoNode? {
        val tree = treeFor(file)
        val node = tree.redo() ?: return null
        applyNode(file, node, replay = true)
        notifyPanelTreeChanged()
        return node
    }

    fun jumpTo(file: VirtualFile, target: UndoNode) {
        val tree = treeFor(file)
        val steps = tree.jumpTo(target)
        applySteps(file, steps)
        notifyPanelTreeChanged()
    }

    private fun applyNode(file: VirtualFile, node: UndoNode, replay: Boolean) {
        val document = FileDocumentManager.getInstance().getDocument(file) ?: return
        val path = file.canonicalPath ?: return
        val tracker = trackers[path]

        tracker?.let { it.suppressRecording = true }
        try {
            ApplicationManager.getApplication().runWriteAction {
                for (entry in if (replay) node.entries else node.entries.reversed()) {
                    applyEntry(document, entry, replay)
                }
            }
        } finally {
            tracker?.let { it.suppressRecording = false }
        }
    }

    private fun applySteps(file: VirtualFile, steps: List<Pair<UndoNode, UndoTree.Direction>>) {
        for ((node, direction) in steps) {
            applyNode(file, node, replay = direction == UndoTree.Direction.REDO)
        }
    }

    private fun applyEntry(document: Document, entry: UndoEntry, replay: Boolean) {
        val startLine = entry.top.coerceIn(0, document.lineCount - 1)

        if (replay) {
            val lineStart = document.getLineStartOffset(startLine)
            val lineEnd = if (startLine + entry.size < document.lineCount)
                    document.getLineStartOffset(startLine + entry.size)
                else document.textLength
            val replacement = entry.lines.joinToString("\n")
            document.replaceString(lineStart, lineEnd, replacement)
        } else {
            val lineStart = document.getLineStartOffset(startLine)
            val lineEnd = if (startLine + entry.lcount - entry.top < document.lineCount)
                    document.getLineStartOffset(startLine + (entry.lcount - entry.top))
                else document.textLength
            val replacement = entry.lines.joinToString("\n")
            document.replaceString(lineStart, lineEnd, replacement)
        }
    }

    private fun loadFromDisk(file: VirtualFile) {
        val undoFile = undoFileFor(file)
        if (!undoFile.exists()) return

        try {
            val result = VimUndoFileParser().parse(undoFile)
            val path = file.canonicalPath ?: return
            trees[path] = result.tree
            log.info("Loaded undo tree from ${undoFile.path} (${result.tree.allNodes().size} nodes)")
            notifyPanelTreeChanged()
        } catch (e: Exception) {
            log.warn("Failed to load undo file ${undoFile.path} (${e.message})")
        }
    }

    fun saveToDisk(file: VirtualFile) {
        val tree = trees[file.canonicalPath] ?: return
        val undoFile = undoFileFor(file)
        val document = ReadAction.compute<Document?, Throwable> { FileDocumentManager.getInstance().getDocument(file) }
        val content = document?.text ?: ""

        try {
            VimUndoFileWriter().write(
                tree = tree,
                file = undoFile,
                fileContent = content,
                lastChangeCount = tree.allNodes().size.toLong(),
                lineCount = content.lines().size.toLong(),
            )
        } catch (e: Exception) {
            log.warn("Failed to write undo file ${undoFile.path} (${e.message})")
        }
    }

    private fun saveToBackground(file: VirtualFile) {
        ApplicationManager.getApplication().executeOnPooledThread { saveToDisk(file) }
    }

    private fun undoFileFor(file: VirtualFile): File {
        val dir = System.getProperty("user.home") + "/.undotree"
        return VimUndoFileWriter.undoFilePath(file.name, dir)
    }

    fun treeFor(file: VirtualFile): UndoTree =
        trees.getOrPut(file.canonicalPath ?: file.path) { UndoTree() }

    private fun notifyPanelTreeChanged() {
        refreshUndoTreePanel(project)
    }
}