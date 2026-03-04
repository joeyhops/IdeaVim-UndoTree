package com.joeyhops.ideavim.undotree.persistence

import com.joeyhops.ideavim.undotree.model.UndoEntry
import com.joeyhops.ideavim.undotree.model.UndoNode
import com.joeyhops.ideavim.undotree.model.UndoTree
import com.joeyhops.ideavim.undotree.persistence.VimUndoFileParser.Companion.ENTRY_END_MAGIC
import com.joeyhops.ideavim.undotree.persistence.VimUndoFileParser.Companion.ENTRY_MAGIC
import com.joeyhops.ideavim.undotree.persistence.VimUndoFileParser.Companion.HEADER_MAGIC
import com.joeyhops.ideavim.undotree.persistence.VimUndoFileParser.Companion.HEADER_END_MAGIC
import com.joeyhops.ideavim.undotree.persistence.VimUndoFileParser.Companion.START_MAGIC
import com.joeyhops.ideavim.undotree.persistence.VimUndoFileParser.Companion.UF_VERSION
import com.joeyhops.ideavim.undotree.persistence.VimUndoFileParser.Companion.SHA256_LEN
import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.charset.Charset
import java.security.MessageDigest

class VimUndoFileWriter {
    fun write(
        tree: UndoTree,
        file: File,
        fileContent: String = "",
        encoding: String = "UTF-8",
        lastChangeCount: Long = 0L,
        lineCount: Long = 0L,
    ) {
        file.parentFile?.mkdirs()
        file.outputStream().buffered().use {
            writeToStream(tree, it, fileContent, encoding, lastChangeCount, lineCount)
        }
    }

    fun writeToStream(
        tree: UndoTree,
        stream: OutputStream,
        fileContent: String = "",
        encoding: String = "UTF-8",
        lastChangeCount: Long = 0L,
        lineCount: Long = 0L,
    ) {
        val charset = try { Charset.forName(encoding) } catch (_:Exception) { Charsets.UTF_8 }
        val dos = DataOutputStream(stream)

        dos.write(START_MAGIC)
        dos.writeShortBE(UF_VERSION)
        dos.writeVimString(encoding, charset)

        val hash = if (fileContent.isNotEmpty()) sha256(fileContent.toByteArray(charset))
            else ByteArray(SHA256_LEN)
        dos.write(hash)

        dos.writeUnsignedInt(lastChangeCount)
        dos.writeUnsignedInt(lineCount)

        val order = dfsOrder(tree.root)
        for ((node, hasAlt) in order) {
            writeHeader(dos, node, hasAlt, charset)
        }

        dos.flush()
    }

    private fun dfsOrder(root: UndoNode): List<Pair<UndoNode, Boolean>> {
        val result = mutableListOf<Pair<UndoNode, Boolean>>()

        fun emitSubtree(node: UndoNode, hasNextSibling: Boolean, out: MutableList<Pair<UndoNode, Boolean>>) {
            out += node to hasNextSibling

            val alts = node.children.drop(1).reversed()
            val primary = node.children.firstOrNull()
            for ((i, alt) in alts.withIndex()) {
                val altHasNext = i < alts.size - 1 || primary != null
                emitSubtree(alt, altHasNext, out)
            }
            if (primary != null) emitSubtree(primary, false, out)
        }

        fun visit(node: UndoNode) {
            val alts = node.children.drop(1).reversed()
            val primary = node.children.firstOrNull()

            for ((i, alt) in alts.withIndex()) {
                val altHasNextSibling = i < alts.size - 1 || primary != null
                emitSubtree(alt, altHasNextSibling, result)
            }

            if (primary != null) emitSubtree(primary, hasNextSibling = false, result)
        }

        visit(root)
        return result
    }

    private fun writeHeader(dos: DataOutputStream, node: UndoNode, hasAlt: Boolean, charset: Charset) {
        dos.writeShortBE(HEADER_MAGIC)
        dos.writeUnsignedInt(node.seq)
        dos.write(if (hasAlt) 1 else 0)
        dos.writeUnsignedInt(node.timestamp)
        dos.writeUnsignedInt(node.saveNr)

        for (entry in node.entries) writeEntry(dos, entry, charset)

        dos.writeShortBE(HEADER_END_MAGIC)
    }

    private fun writeEntry(dos: DataOutputStream, entry: UndoEntry, charset: Charset) {
        dos.writeShortBE(ENTRY_MAGIC)
        dos.writeUnsignedInt(entry.top.toLong())
        dos.writeUnsignedInt(entry.bot.toLong())
        dos.writeUnsignedInt(entry.lcount.toLong())
        dos.writeUnsignedInt(entry.size.toLong())
        for (line in entry.lines) dos.writeVimString(line, charset)
        dos.writeShortBE(ENTRY_END_MAGIC)
    }

    private fun DataOutputStream.writeShortBE(value: Int) {
        write((value ushr 8) and 0xff)
        write(value and 0xff)
    }

    private fun DataOutputStream.writeUnsignedInt(value: Long) {
        write(((value ushr 24) and 0xff).toInt())
        write(((value ushr 16) and 0xff).toInt())
        write(((value ushr 8) and 0xff).toInt())
        write((value and 0xff).toInt())
    }

    private fun DataOutputStream.writeVimString(s: String, charset: Charset) {
        val bytes = s.toByteArray(charset)
        writeUnsignedInt(bytes.size.toLong())
        if (bytes.isNotEmpty()) write(bytes)
    }

    private fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    companion object {
        fun undoFilePath(filePath: String, undoDir: String? = null): File {
            val escaped = filePath.replace(File.separator, "%")
            return if (undoDir != null) File(undoDir, "$escaped.un~")
            else File("$filePath.un~")
        }
    }
}