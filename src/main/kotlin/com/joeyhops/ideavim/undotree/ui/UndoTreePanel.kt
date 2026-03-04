package com.joeyhops.ideavim.undotree.ui

import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import com.joeyhops.ideavim.undotree.model.UndoNode
import com.joeyhops.ideavim.undotree.model.UndoTree
import java.awt.*
import java.awt.event.*
import java.awt.geom.QuadCurve2D
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.swing.JPanel

class UndoTreePanel : JPanel() {

    private val colBg          = JBColor(Color(0x1e1e2e), Color(0xfafafa))
    private val colCurrentNode = JBColor(Color(0xcba6f7), Color(0x7c3aed))
    private val colBranchNode  = JBColor(Color(0x89b4fa), Color(0x2563eb))
    private val colAltNode     = JBColor(Color(0x6c7086), Color(0x9ca3af))
    private val colEdgePrimary = JBColor(Color(0x585b70), Color(0xd1d5db))
    private val colEdgeAlt     = JBColor(Color(0x45475a), Color(0xe5e7eb))
    private val colTimestamp   = JBColor(Color(0x6c7086), Color(0x9ca3af))
    private val colSavedRing   = JBColor(Color(0xa6e3a1), Color(0x16a34a))
    private val colSelected    = JBColor(Color(0xf38ba8), Color(0xdc2626))

    private val NODE_RADIUS  = JBUI.scale(8)
    private val CELL_W       = JBUI.scale(36)
    private val CELL_H       = JBUI.scale(32)
    private val MARGIN_LEFT  = JBUI.scale(20)
    private val MARGIN_TOP   = JBUI.scale(16)
    private val TS_OFFSET_X  = JBUI.scale(12)

    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss")
        .withZone(ZoneId.systemDefault())

    private val fontMono = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(11f).toInt())
    private val fontBold = Font(Font.MONOSPACED, Font.BOLD,  JBUI.scaleFontSize(11f).toInt())

    private var tree: UndoTree? = null
    private var layoutNodes: List<LayoutNode> = emptyList()

    var selectedNode: UndoNode? = null
        private set

    var onRestoreRequested: ((UndoNode) -> Unit)? = null

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    fun setTree(t: UndoTree) {
        tree         = t
        selectedNode = t.current
        relayout(t)
        repaint()
    }

    fun clearSelection() { selectedNode = null; repaint() }
    fun selectNode(node: UndoNode) { selectedNode = node; repaint() }

    fun moveSelectionUp() {
        val sorted = layoutNodes.sortedBy { it.gridY }
        val idx = sorted.indexOfFirst { it.node == selectedNode }
        if (idx > 0) { selectedNode = sorted[idx - 1].node; repaint() }
    }

    fun moveSelectionDown() {
        val sorted = layoutNodes.sortedBy { it.gridY }
        val idx = sorted.indexOfFirst { it.node == selectedNode }
        if (idx in 0 until sorted.size - 1) { selectedNode = sorted[idx + 1].node; repaint() }
    }

    // -----------------------------------------------------------------------
    // Layout
    // -----------------------------------------------------------------------

    private data class LayoutNode(
        val node: UndoNode,
        val gridX: Int,
        val gridY: Int,
        val px: Int,
        val py: Int,
    )

    private fun relayout(t: UndoTree) {
        val result   = mutableListOf<LayoutNode>()
        val maxDepth = t.depth()
        var nextCol  = 1

        fun layoutSubtree(node: UndoNode, col: Int, depth: Int) {
            if (node == t.root) {
                node.children.forEachIndexed { i, child ->
                    layoutSubtree(child, if (i == 0) col else nextCol++, depth)
                }
                return
            }
            val row = maxDepth - depth
            val px  = MARGIN_LEFT + col * CELL_W + CELL_W / 2
            val py  = MARGIN_TOP  + row * CELL_H + CELL_H / 2
            result += LayoutNode(node, col, row, px, py)
            node.children.forEachIndexed { i, child ->
                layoutSubtree(child, if (i == 0) col else nextCol++, depth + 1)
            }
        }

        layoutSubtree(t.root, 0, 0)
        layoutNodes = result

        val w = (layoutNodes.maxOfOrNull { it.gridX } ?: 0) * CELL_W + MARGIN_LEFT * 2 + 160
        val h = (layoutNodes.maxOfOrNull { it.gridY } ?: 0) * CELL_H + MARGIN_TOP  * 2
        preferredSize = Dimension(w.coerceAtLeast(240), h.coerceAtLeast(100))
        revalidate()
    }

    // -----------------------------------------------------------------------
    // Painting
    // -----------------------------------------------------------------------

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val g2 = g as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,      RenderingHints.VALUE_ANTIALIAS_ON)
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

        background = colBg
        g2.color = colBg
        g2.fillRect(0, 0, width, height)

        if (layoutNodes.isEmpty()) {
            g2.color = colAltNode
            g2.font  = fontMono
            val msg = "No changes recorded yet"
            val fm  = g2.fontMetrics
            g2.drawString(msg, (width - fm.stringWidth(msg)) / 2, height / 2)
            return
        }

        drawEdges(g2)
        drawNodes(g2)
    }

    private fun drawEdges(g2: Graphics2D) {
        val byNode = layoutNodes.associateBy { it.node }
        for (ln in layoutNodes) {
            val parent   = ln.node.parent ?: continue
            val parentLn = byNode[parent] ?: continue
            val isPrimary = parent.children.firstOrNull() == ln.node

            g2.color  = if (isPrimary) colEdgePrimary else colEdgeAlt
            g2.stroke = if (isPrimary)
                BasicStroke(JBUI.scale(1.5f))
            else
                BasicStroke(JBUI.scale(1f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                    1f, floatArrayOf(JBUI.scale(4f), JBUI.scale(3f)), 0f)

            if (ln.px == parentLn.px) {
                g2.drawLine(ln.px, ln.py, parentLn.px, parentLn.py)
            } else {
                g2.draw(QuadCurve2D.Float(
                    ln.px.toFloat(), ln.py.toFloat(),
                    ln.px.toFloat(), parentLn.py.toFloat(),
                    parentLn.px.toFloat(), parentLn.py.toFloat(),
                ))
            }
        }
    }

    private fun drawNodes(g2: Graphics2D) {
        val t  = tree ?: return
        val r  = NODE_RADIUS
        val tsX = (layoutNodes.maxOfOrNull { it.px } ?: 0) + TS_OFFSET_X + r

        for (ln in layoutNodes) {
            val node       = ln.node
            val isCurrent  = node == t.current
            val isSelected = node == selectedNode
            val isBranch   = node.isCurrentBranch
            val isSaved    = node.saveNr > 0L

            val nodeColor = when {
                isCurrent -> colCurrentNode
                isBranch  -> colBranchNode
                else      -> colAltNode
            }

            // Filled circle — full size for current/branch, small dot for alts
            val drawR = if (isCurrent || isBranch) r else r / 2
            g2.color = nodeColor
            g2.fillOval(ln.px - drawR, ln.py - drawR, drawR * 2, drawR * 2)

            // Selection ring
            if (isSelected) {
                g2.color  = colSelected
                g2.stroke = BasicStroke(JBUI.scale(2f))
                g2.drawOval(ln.px - r - 2, ln.py - r - 2, (r + 2) * 2, (r + 2) * 2)
            }

            // Saved ring
            if (isSaved) {
                g2.color  = colSavedRing
                g2.stroke = BasicStroke(JBUI.scale(1.5f))
                g2.drawOval(ln.px - r - 4, ln.py - r - 4, (r + 4) * 2, (r + 4) * 2)
            }

            // Timestamp label
            val ts    = TIME_FMT.format(Instant.ofEpochSecond(node.timestamp))
            val label = if (isCurrent) "* $ts" else "  $ts"
            g2.font   = if (isCurrent) fontBold else fontMono
            g2.color  = if (isCurrent || isBranch) colBranchNode else colTimestamp
            g2.drawString(label, tsX, ln.py + g2.fontMetrics.ascent / 2)
        }
    }

    // -----------------------------------------------------------------------
    // Mouse interaction
    // -----------------------------------------------------------------------

    init {
        background  = colBg
        isFocusable = true

        addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                hitTest(e.x, e.y)?.let { node ->
                    selectedNode = node
                    repaint()
                    if (e.clickCount == 2) onRestoreRequested?.invoke(node)
                }
            }
        })

        addMouseMotionListener(object : MouseMotionAdapter() {
            override fun mouseMoved(e: MouseEvent) {
                val node = hitTest(e.x, e.y)
                toolTipText = node?.let {
                    val ts = TIME_FMT.format(Instant.ofEpochSecond(it.timestamp))
                    "seq=${it.seq}  time=$ts  ${if (it.isSaved) "✦ saved" else ""}"
                }
                cursor = if (node != null) Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                else Cursor.getDefaultCursor()
            }
        })
    }

    private fun hitTest(x: Int, y: Int): UndoNode? {
        val r = NODE_RADIUS + JBUI.scale(4)
        return layoutNodes.firstOrNull {
            val dx = it.px - x; val dy = it.py - y
            dx * dx + dy * dy <= r * r
        }?.node
    }
}








