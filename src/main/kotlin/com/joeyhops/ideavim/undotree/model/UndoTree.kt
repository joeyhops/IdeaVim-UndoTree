package com.joeyhops.ideavim.undotree.model

class UndoTree {
    val root: UndoNode = UndoNode(seq = 0L, timestamp = 0L, saveNr = 0L, entries = emptyList())

    var current: UndoNode = root
        private set

    private var seqLast: Long = 0L

    fun recordChange(entries: List<UndoEntry>, timestamp: Long = System.currentTimeMillis() / 1000): UndoNode {
        seqLast++
        val node = UndoNode(
            seq = seqLast,
            timestamp = timestamp,
            saveNr = 0L,
            entries = entries
        )
        node.parent = current

        current.children.add(0, node)
        current = node
        markCurrentBranch()
        return node
    }

    fun markSaved() {
        val saveNr = (allNodes().maxOfOrNull { it.saveNr } ?: 0L) + 1L
    }

    fun undo(): UndoNode? {
        val from = current
        val to = current.parent ?: return null
        current = to
        markCurrentBranch()
        return from
    }

    fun redo(): UndoNode? {
        val to = current.primaryChild ?: return null
        current = to
        markCurrentBranch()
        return to
    }

    fun jumpTo(target: UndoNode): List<Pair<UndoNode, Direction>> {
        if (target == current) return emptyList()

        val fromPath = pathToRoot(current)
        val toPath = pathToRoot(target)

        val fromSet = fromPath.toHashSet()
        val lca = toPath.first { it in fromSet }

        val undoSteps = fromPath.takeWhile { it != lca }.map { it to Direction.UNDO }
        val redoSteps = toPath.takeWhile { it != lca }.reversed().map { it to Direction.REDO }

        current = target
        markCurrentBranch()

        return undoSteps + redoSteps
    }

    enum class Direction { UNDO, REDO }

    fun allNodes(): List<UndoNode> {
        val result = mutableListOf<UndoNode>()
        fun dfs(n: UndoNode) { result += n; n.children.forEach { dfs(it) } }
        dfs(root)
        return result
    }

    fun pathToRoot(node: UndoNode): List<UndoNode> {
        val path = mutableListOf<UndoNode>()
        var cur: UndoNode? = node
        while (cur != null) { path += cur; cur = cur.parent}
        return path
    }

    fun isOnCurrentBranch(node: UndoNode): Boolean = node in pathToRoot(current).toHashSet()

    private fun markCurrentBranch() {
        val onPath = pathToRoot(current).toHashSet()
        allNodes().forEach { it.isCurrentBranch = it in onPath }
    }

    fun depth(): Int {
        fun d(n: UndoNode): Int = if (n.children.isEmpty()) 0 else 1 + (n.children.maxOfOrNull { d(it) } ?: 0)
        return d(root)
    }
}