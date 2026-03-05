package com.joeyhops.ideavim.undotree.model

data class UndoEntry(
    val offset: Int,
    val oldText: String,
    val newText: String,
    val top: Int,
    val bot: Int,
    val lcount: Int,
    val lines: List<String> = oldText.lines(),
) {
    val size: Int get() = lines.size
}