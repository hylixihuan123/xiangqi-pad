package com.sojourners.xiangqi.model

import com.sojourners.xiangqi.board.FenParser

/**
 * 树形棋谱节点。每个节点代表一步棋（根节点 move=null 代表初始局面）。
 * children[0] = 主线着法，children[1+] = 变招分支。
 */
class GameNode(
    /** 到达此节点的着法，根节点为 null */
    val move: Move?,
    /** 父节点，根节点为 null */
    val parent: GameNode? = null,
    /** 着法注解 */
    var comment: String = ""
) {
    /** 子节点列表：首位为主线，后续为变招 */
    val children: MutableList<GameNode> = mutableListOf()

    /** 当前节点的局面 FEN */
    val fen: String

    val isRoot: Boolean get() = move == null && parent == null
    val isLeaf: Boolean get() = children.isEmpty()
    val depth: Int
    val branchIndex: Int get() = parent?.children?.indexOf(this) ?: -1
    val hasVariations: Boolean get() = children.size > 1
    val isMainLine: Boolean get() = branchIndex <= 0

    init {
        if (isRoot) {
            fen = ROOT_PLACEHOLDER
            depth = 0
        } else {
            if (move == null) {
                fen = parent!!.fen
                depth = parent.depth
            } else {
                val bs = FenParser.parseFen(parent!!.fen)
                val boardState = bs.makeMove(move)
                fen = boardState.toFen()
                depth = parent.depth + 1
            }
        }
    }

    /** 沿主线（children[0]）追加新着法，返回新节点 */
    fun addMainMove(move: Move, comment: String = ""): GameNode {
        if (children.isEmpty()) {
            val node = GameNode(move, this, comment)
            children.add(node)
            return node
        }
        var current = children[0]
        while (current.children.isNotEmpty()) {
            current = current.children[0]
        }
        val node = GameNode(move, current, comment)
        current.children.add(node)
        return node
    }

    /** 在当前节点下添加变招分支（检查去重），返回已有或新节点 */
    fun addVariation(move: Move, comment: String = ""): GameNode {
        val ucci = move.toUcci()
        for (child in children) {
            if (child.move?.toUcci() == ucci) return child
        }
        val node = GameNode(move, this, comment)
        children.add(node)
        return node
    }

    /** 删除指定子节点及其子树 */
    fun removeChild(child: GameNode): Boolean = children.remove(child)

    /** 将 children[index] 提升为主线（交换到 children[0]） */
    fun promoteChild(index: Int) {
        if (index in 1 until children.size) {
            val item = children.removeAt(index)
            children.add(0, item)
        }
    }

    /** 从父节点中删除自身，返回父节点（新定位点） */
    fun deleteSelf(): GameNode? {
        val p = parent ?: return null
        p.removeChild(this)
        return p
    }

    /** 从根到此节点的 UCCI 着法路径（用于引擎 position moves） */
    fun toUcciPath(): List<String> {
        val path = mutableListOf<String>()
        var node: GameNode? = this
        while (node != null) {
            node.move?.toUcci()?.let { path.add(it) }
            node = node.parent
        }
        return path.reversed()
    }

    /** 从根到此节点的中文记谱路径 */
    fun toChineseNotationPath(initialBoard: BoardState): List<String> {
        val path = mutableListOf<String>()
        val moves = toUcciPath()
        var board = initialBoard
        for (ucci in moves) {
            val move = Move.fromUcci(ucci) ?: continue
            val chinese = move.toChineseNotation(board)
            path.add(chinese)
            board = board.makeMove(move)
        }
        return path
    }

    /** 沿 children[0] 走到主线末尾 */
    fun mainLineLeaf(): GameNode {
        var node = this
        while (node.children.isNotEmpty()) {
            node = node.children[0]
        }
        return node
    }

    /** 沿 children[0] 走到第 n 步（0 = 根节点），超限返回当前节点 */
    fun goToDepth(targetDepth: Int): GameNode {
        var node: GameNode = this
        while (node.depth < targetDepth && node.children.isNotEmpty()) {
            node = node.children[0]
        }
        return node
    }

    /** 获取当前节点的第 index 个子节点，越界返回 null */
    fun getChild(index: Int): GameNode? = children.getOrNull(index)

    /** 获取根节点 */
    fun getRoot(): GameNode {
        var node = this
        while (node.parent != null) node = node.parent!!
        return node
    }

    companion object {
        private const val ROOT_PLACEHOLDER = ""

        /** 创建根节点 */
        fun createRoot(fen: String = BoardState.INITIAL_FEN): GameNode {
            val root = GameNode(null, null, "")
            setFenInternal(root, fen)
            return root
        }

        /** 从线性 UCCI 着法列表和初始 FEN 构建主线树 */
        fun fromUcciList(fen: String, ucciMoves: List<String>, comments: List<String> = emptyList()): GameNode {
            val root = createRoot(fen)
            var current = root
            val boardState = FenParser.parseFen(fen)
            var bs = boardState
            for ((i, ucci) in ucciMoves.withIndex()) {
                val move = Move.fromUcci(ucci) ?: continue
                val fullMove = move.copy(piece = bs.board[move.from.row][move.from.col])
                val comment = comments.getOrNull(i) ?: ""
                val node = GameNode(fullMove, current, comment)
                current.children.add(node)
                bs = bs.makeMove(node.move!!)
                current = node
            }
            return root
        }

        internal fun setFenInternal(node: GameNode, fen: String) {
            val field = GameNode::class.java.getDeclaredField("fen")
            field.isAccessible = true
            field.set(node, fen)
        }
    }
}
