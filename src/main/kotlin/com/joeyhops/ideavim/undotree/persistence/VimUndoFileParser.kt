package com.joeyhops.ideavim.undotree.persistence

import com.joeyhops.ideavim.undotree.model.UndoEntry
import com.joeyhops.ideavim.undotree.model.UndoNode
import com.joeyhops.ideavim.undotree.model.UndoTree
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset

class VimUndoFileParser {
    companion object {
        val START_MAGIC = "Vim undofile\n\r".toByteArray(Charsets.ISO_8859_1)
        const val UF_VERSION = 2
        const val HEADER_MAGIC = 0x5fd0
        const val HEADER_END_MAGIC = 0xe7aa
        const val ENTRY_MAGIC = 0xf518
        const val ENTRY_END_MAGIC = 0x3581
        const val SHA256_LEN = 32
    }

    data class ParseResult(
        val tree: UndoTree,
        val fileHash: ByteArray,
        val encoding: String,
        val lastChangeCount: Long,
        val savedLineCount: Long,
        )

    fun parse(file: File): ParseResult = file.inputStream().buffered().use { parse(it) }

    fun parse(stream: InputStream): ParseResult {
        val dis = DataInputStream(stream)

        val magic = ByteArray(START_MAGIC.size)
        dis.readFully(magic)
        if (!magic.contentEquals(START_MAGIC))
            throw VimUndoFormatException("Bad magic - not a vim undo file")

        val version = dis.readUnsignedShort()
        if (version != UF_VERSION)
            throw VimUndoFormatException("Unsupported undo file verison: $version (expected: $UF_VERSION)")

        val encoding = dis.readVimString()

        val fileHash = ByteArray(SHA256_LEN)
        dis.readFully(fileHash)

        val lastChangeCount = dis.readUnsignedInt()
        val savedLineCount = dis.readUnsignedInt()

        val tree = UndoTree()
        parseHeaders(dis, tree, encoding)

        return ParseResult(
            tree = tree,
            fileHash = fileHash,
            encoding = encoding.ifBlank { "utf-8" },
            lastChangeCount = lastChangeCount,
            savedLineCount = savedLineCount,
        )
    }

    private fun parseHeaders(dis: DataInputStream, tree: UndoTree, encoding: String) {
        val charset = try { Charset.forName(encoding) } catch (_:Exception) { Charsets.UTF_8 }

        val stack = ArrayDeque<UndoNode>()
        stack.addLast(tree.root)

        var currentSeq = 0L

        try {
            while (true) {
                val marker = dis.readUnsignedShort()
                when (marker) {
                    HEADER_MAGIC -> {
                        val (node, hasAlt) = readHeader(dis, charset)

                        val parent = stack.lastOrNull() ?: tree.root
                        node.parent = parent
                        parent.children.add(node)

                        if (hasAlt) {
                            // sibling should attach to the same parent
                        } else {
                            stack.addLast(node)
                        }

                        if (node.seq > currentSeq) currentSeq = node.seq
                    }
                    else -> {
                        break
                    }
                }
            }
        } catch (_: EOFException) {}
    }

    private fun readHeader(dis: DataInputStream, charset: Charset): Pair<UndoNode, Boolean> {
        val seq = dis.readUnsignedInt()
        val hasAlt = dis.read() != 0
        val time = dis.readUnsignedInt()
        val saveNr = dis.readUnsignedInt()

        val entries = mutableListOf<UndoEntry>()

        var next = dis.readUnsignedShort()
        while (next != HEADER_END_MAGIC) {
            if (next != ENTRY_MAGIC)
                throw VimUndoFormatException("Expected ENTRY_MAGIC (0x${ENTRY_MAGIC.toString(16)}), got 0x${next.toString(16)}")

            entries += readEntry(dis, charset)
            next = dis.readUnsignedShort()
        }

        val node = UndoNode(
            seq = seq,
            timestamp = time,
            saveNr = saveNr,
            entries = entries,
        )
        return node to hasAlt
    }

    private fun readEntry(dis: DataInputStream, charset: Charset): UndoEntry {
        val top = dis.readUnsignedInt().toInt()
        val bot = dis.readUnsignedInt().toInt()
        val lcount = dis.readUnsignedInt().toInt()
        val size = dis.readUnsignedInt().toInt()

        val lines = (0 until size).map { dis.readVimString(charset) }

        val endMagic = dis.readUnsignedShort()
        if (endMagic != ENTRY_END_MAGIC)
            throw VimUndoFormatException("Expected ENTRY_END_MAGIC (0x${ENTRY_END_MAGIC.toString(16)}), got 0x${endMagic.toString(16)}")

        val oldText = lines.joinToString("\n")
        return UndoEntry(
            offset = 0,
            oldText = oldText,
            newText = "",
            top = top,
            bot = bot,
            lcount = lcount,
            lines = lines
        )
    }

    private fun DataInputStream.readVimString(charset: Charset = Charsets.UTF_8): String {
        val len = readUnsignedInt().toInt()
        if (len == 0) return ""
        val bytes = ByteArray(len)
        readFully(bytes)
        return String(bytes, charset)
    }

    private fun DataInputStream.readUnsignedInt(): Long {
        val b0 = read().toLong()
        val b1 = read().toLong()
        val b2 = read().toLong()
        val b3 = read().toLong()
        if (listOf(b0, b1, b2, b3).any { it < 0 }) throw EOFException()
        return (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
    }
}

class VimUndoFormatException(message: String) : Exception(message)