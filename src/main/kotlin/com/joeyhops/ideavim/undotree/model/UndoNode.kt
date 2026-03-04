package com.joeyhops.ideavim.undotree.model

data class UndoNode (
    val seq: Long,
    val timestamp: Long,
    val saveNr: Long,
    val entries: List<UndoEntry>,
    ){
    var parent: UndoNode? = null

    var children: MutableList<UndoNode> = mutableListOf()

    var isCurrentBranch: Boolean = false

    var layoutX: Int = 0
    var layoutY: Int = 0

    val isRoot: Boolean get() = seq == 0L
    val isSaved: Boolean get() = saveNr > 0L

    val altBranches: List<UndoNode> get() = if (children.size > 1) children.drop(1) else emptyList()
    val primaryChild: UndoNode? get() = children.firstOrNull()

    override fun toString(): String =
        "UndoNode(seq=$seq, children=${children.size}, saved=$isSaved, t=$timestamp)"
}