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
import com.joeyhops.ideavim.undotree.UndoTreeService
import com.joeyhops.ideavim.undotree.model.UndoEntry

class DocumentChangeTracker(
    private val project: Project,
    private val document: Document,
    private val service: UndoTreeService
): DocumentListener, CommandListener {
    private val log = logger<DocumentChangeTracker>()

    private val pendingEntries = mutableListOf<UndoEntry>()

    @Volatile var suppressRecording: Boolean = false

    override fun beforeDocumentChange(event: DocumentEvent) {}

    override fun documentChanged(event: DocumentEvent) {
        if (suppressRecording) return
        pendingEntries += event.toUndoEntry()
    }

    override fun commandStarted(event: CommandEvent) {
        pendingEntries.clear()
    }

    override fun commandFinished(event: CommandEvent) {
        if (pendingEntries.isEmpty()) return
        if (suppressRecording) { pendingEntries.clear(); return }

        val file = FileDocumentManager.getInstance().getFile(document) ?: run {
            pendingEntries.clear()
            return
        }

        val entries = pendingEntries.toList()
        pendingEntries.clear()

        ApplicationManager.getApplication().invokeLater {
            service.recordChange(file, entries)
        }
    }

    fun commandCancelled(event: CommandEvent){
        pendingEntries.clear()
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
        val oldText = oldFragment.toString()
        val newText = newFragment.toString()
        val startLine = document.getLineNumber(offset)
        val endLine = document.getLineNumber(
            (offset + newText.length).coerceAtMost(document.textLength))


        return UndoEntry(
            offset = offset,
            oldText = oldText,
            newText = newText,
            top = startLine,
            bot = endLine + 1,
            lcount = document.lineCount,
            lines = if (oldText.isEmpty()) emptyList() else oldText.lines(),
        )
    }
}