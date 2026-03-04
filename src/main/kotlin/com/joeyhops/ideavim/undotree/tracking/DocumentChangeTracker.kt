package com.joeyhops.ideavim.undotree.tracking

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.CommandEvent
import com.intellij.openapi.command.CommandListener
import com.intellij.openapi.editor.Document
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.joeyhops.ideavim.undotree.UndoTreeService
import com.joeyhops.ideavim.undotree.model.UndoEntry

class DocumentChangeTracker(
    private val project: Project,
    private val document: Document,
    private val service: UndoTreeService
): DocumentListener, CommandListener {
    private val log = logger<DocumentChangeTracker>()

    private val pendingEvents = mutableListOf<DocumentEvent>()

    @Volatile var suppressRecording: Boolean = false

    override fun beforeDocumentChange(event: DocumentEvent) {}

    override fun documentChanged(event: DocumentEvent) {
        if (suppressRecording) return
        pendingEvents += event
    }

    override fun commandStarted(event: CommandEvent) {
        pendingEvents.clear()
    }

    override fun commandFinished(event: CommandEvent) {
        if (pendingEvents.isEmpty()) return
        if (suppressRecording) { pendingEvents.clear(); return }

        val file = FileDocumentManager.getInstance().getFile(document) ?: run {
            pendingEvents.clear()
            return
        }

        val entries = pendingEvents.map { it.toUndoEntry() }
        pendingEvents.clear()

        ApplicationManager.getApplication().invokeLater {
            service.recordChange(file, entries)
        }
    }

    fun commandCancelled(event: CommandEvent){
        pendingEvents.clear()
    }

    fun attach() {
        document.addDocumentListener(this)
        project.messageBus.connect().subscribe(CommandListener.TOPIC, this)
        log.debug("UndoTree tracker attached to ${FileDocumentManager.getInstance().getFile(document)?.path}")
    }

    fun detach() {
        document.removeDocumentListener(this)
        log.debug("UndoTree tracker detached")
    }

    private fun DocumentEvent.toUndoEntry(): UndoEntry {
        val startLine = document.getLineNumber(offset)
        val endLine = document.getLineNumber(offset + newLength.coerceAtLeast(0))

        val oldText = oldFragment.toString()
        val oldLines = if (oldText.isEmpty()) emptyList() else oldText.split("\n")

        return UndoEntry(
            top = startLine,
            bot = endLine + 1,
            lcount = document.lineCount,
            lines = oldLines,
        )
    }

    private val DocumentEvent.newLength: Int
        get() = newFragment.length
}