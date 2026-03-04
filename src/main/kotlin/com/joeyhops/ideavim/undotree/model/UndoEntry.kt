package com.joeyhops.ideavim.undotree.model

data class UndoEntry(
    val top: Int,
    val bot: Int,
    val lcount: Int,
    val lines: List<String>,
) {
    val size: Int get() = lines.size
}