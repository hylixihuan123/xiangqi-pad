package com.sojourners.xiangqi.book

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.BookData
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.Piece
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * OBK 格式 (兵河五四) 开局库
 * 使用 T-CHESS 兼容 Zobrist 哈希查询 SQLite 数据库
 */
class ObkBook(
    private val dbPath: String,
    override val name: String = "OBK开局库"
) : OpeningBook {

    private var db: SQLiteDatabase? = null

    private val bookFileName: String = File(dbPath).name

    private fun getDb(writable: Boolean = false): SQLiteDatabase {
        val current = db
        if (current != null && current.isOpen && (!writable || !current.isReadOnly)) {
            return current
        }
        current?.close()
        val flags = if (writable) SQLiteDatabase.OPEN_READWRITE else SQLiteDatabase.OPEN_READONLY
        val d = SQLiteDatabase.openDatabase(dbPath, null, flags)
        db = d
        return d
    }

    override suspend fun query(state: BoardState): List<BookData> = withContext(Dispatchers.IO) {
        try {
            queryDirect(state)
        } catch (e: Exception) {
            android.util.Log.e("ObkBook", "查询失败: ${e.message}")
            emptyList()
        }
    }

    fun deleteBranch(state: BoardState, ucciMove: String): Int {
        val database = getDb(writable = true)
        val visited = mutableSetOf<String>()
        database.beginTransaction()
        return try {
            val count = deleteBranchDirect(database, state, ucciMove, visited)
            database.setTransactionSuccessful()
            count
        } finally {
            database.endTransaction()
            close()
        }
    }

    fun updateMove(state: BoardState, data: BookData): Int {
        val database = getDb(writable = true)
        return try {
            updateEntry(database, state, data, leftRightSwap = false) +
                updateEntry(database, state, data, leftRightSwap = true)
        } finally {
            close()
        }
    }

    fun insertMoves(entries: List<Pair<BoardState, BookData>>): Int {
        if (entries.isEmpty()) return 0
        val database = getDb(writable = true)
        database.beginTransaction()
        return try {
            var inserted = 0
            entries.forEach { (state, data) ->
                inserted += insertEntry(database, state, data)
            }
            database.setTransactionSuccessful()
            inserted
        } finally {
            database.endTransaction()
            close()
        }
    }

    fun upsertMoves(entries: List<Pair<BoardState, BookData>>): Int {
        if (entries.isEmpty()) return 0
        val database = getDb(writable = true)
        database.beginTransaction()
        return try {
            var saved = 0
            entries.forEach { (state, data) ->
                saved += upsertEntry(database, state, data)
            }
            database.setTransactionSuccessful()
            saved
        } finally {
            database.endTransaction()
            close()
        }
    }

    private fun queryDirect(state: BoardState): List<BookData> {
        val results = mutableListOf<BookData>()

        val hashNormal = TChessZobrist.getZobristFromBoard(state.board, state.redGo, false)
        results.addAll(queryByHash(hashNormal, leftRightSwap = false))

        val hashSwap = TChessZobrist.getZobristFromBoard(state.board, state.redGo, true)
        if (hashSwap != hashNormal) {
            results.addAll(queryByHash(hashSwap, leftRightSwap = true))
        }

        return results
    }

    private fun queryByHash(hash: Long, leftRightSwap: Boolean): List<BookData> {
        val database = getDb()
        val results = mutableListOf<BookData>()

        val sql = if (hash < 0) {
            val d = java.lang.Double.longBitsToDouble(hash)
            "SELECT vmove, vscore, vwin, vdraw, vlost, vmemo FROM bhobk WHERE cast(vkey as double) = $d and vvalid = 1"
        } else {
            "SELECT vmove, vscore, vwin, vdraw, vlost, vmemo FROM bhobk WHERE cast(vkey as integer) = $hash and vvalid = 1"
        }

        val cursor = database.rawQuery(sql, null)
        cursor.use {
            while (it.moveToNext()) {
                try {
                    val vmove = it.getInt(0)
                    val vscore = it.getInt(1)
                    val vwin = it.getInt(2)
                    val vdraw = it.getInt(3)
                    val vlost = it.getInt(4)
                    val vmemo = it.getString(5) ?: ""

                    val ucci = TChessZobrist.getMoveFromVmove(vmove, leftRightSwap)
                        ?: continue

                    val total = vwin + vdraw + vlost
                    val winRate = if (total > 0) (vwin + vdraw / 2.0f) / total else 0f

                    results.add(
                        BookData(
                            move = ucci,
                            score = vscore,
                            winRate = winRate,
                            count = total,
                            winNum = vwin,
                            drawNum = vdraw,
                            loseNum = vlost,
                            note = vmemo,
                            source = bookFileName
                        )
                    )
                } catch (e: Exception) {
                }
            }
        }
        return results
    }

    private fun deleteBranchDirect(
        database: SQLiteDatabase,
        state: BoardState,
        ucciMove: String,
        visited: MutableSet<String>
    ): Int {
        val move = Move.fromUcci(ucciMove) ?: throw IllegalArgumentException("无效着法: $ucciMove")
        val key = "${state.toFen()}|$ucciMove"
        if (!visited.add(key)) return 0

        var deleted = 0
        deleted += deleteEntry(database, state, ucciMove, leftRightSwap = false)
        deleted += deleteEntry(database, state, ucciMove, leftRightSwap = true)

        val piece = state[move.from]
        if (piece == Piece.EMPTY) return deleted
        val nextState = state.makeMove(move.copy(piece = piece, captured = state[move.to]))
        val childMoves = queryDirect(nextState)
        childMoves.forEach { child ->
            deleted += deleteBranchDirect(database, nextState, child.move, visited)
        }
        return deleted
    }

    private fun deleteEntry(
        database: SQLiteDatabase,
        state: BoardState,
        ucciMove: String,
        leftRightSwap: Boolean
    ): Int {
        val hash = TChessZobrist.getZobristFromBoard(state.board, state.redGo, leftRightSwap)
        val vmove = TChessZobrist.getVmoveFromMove(ucciMove, leftRightSwap)
            ?: throw IllegalArgumentException("无法编码着法: $ucciMove")
        val keyExpr = if (hash < 0) "cast(vkey as double) = ?" else "cast(vkey as integer) = ?"
        val keyArg = if (hash < 0) java.lang.Double.longBitsToDouble(hash).toString() else hash.toString()
        return database.delete("bhobk", "$keyExpr AND vmove = ?", arrayOf(keyArg, vmove.toString()))
    }

    private fun updateEntry(
        database: SQLiteDatabase,
        state: BoardState,
        data: BookData,
        leftRightSwap: Boolean
    ): Int {
        val hash = TChessZobrist.getZobristFromBoard(state.board, state.redGo, leftRightSwap)
        val vmove = TChessZobrist.getVmoveFromMove(data.move, leftRightSwap)
            ?: throw IllegalArgumentException("无法编码着法: ${data.move}")
        val keyExpr = if (hash < 0) "cast(vkey as double) = ?" else "cast(vkey as integer) = ?"
        val keyArg = if (hash < 0) java.lang.Double.longBitsToDouble(hash).toString() else hash.toString()
        val values = ContentValues().apply {
            put("vscore", data.score)
            put("vwin", data.winNum)
            put("vdraw", data.drawNum)
            put("vlost", data.loseNum)
            put("vmemo", data.note)
        }
        return database.update("bhobk", values, "$keyExpr AND vmove = ?", arrayOf(keyArg, vmove.toString()))
    }

    private fun insertEntry(database: SQLiteDatabase, state: BoardState, data: BookData): Int {
        val hash = TChessZobrist.getZobristFromBoard(state.board, state.redGo, false)
        val vmove = TChessZobrist.getVmoveFromMove(data.move, false)
            ?: throw IllegalArgumentException("无法编码着法: ${data.move}")
        if (hasEntry(database, hash, vmove)) return 0
        insertEntryDirect(database, hash, vmove, data)
        return 1
    }

    private fun upsertEntry(database: SQLiteDatabase, state: BoardState, data: BookData): Int {
        val updated = updateEntry(database, state, data, leftRightSwap = false) +
            updateEntry(database, state, data, leftRightSwap = true)
        if (updated > 0) return 1

        val hash = TChessZobrist.getZobristFromBoard(state.board, state.redGo, false)
        val vmove = TChessZobrist.getVmoveFromMove(data.move, false)
            ?: throw IllegalArgumentException("无法编码着法: ${data.move}")
        insertEntryDirect(database, hash, vmove, data)
        return 1
    }

    private fun insertEntryDirect(database: SQLiteDatabase, hash: Long, vmove: Int, data: BookData) {
        val values = ContentValues().apply {
            if (hash < 0) put("vkey", java.lang.Double.longBitsToDouble(hash)) else put("vkey", hash)
            put("vmove", vmove)
            put("vscore", data.score)
            put("vwin", data.winNum)
            put("vdraw", data.drawNum)
            put("vlost", data.loseNum)
            put("vmemo", data.note)
            put("vvalid", 1)
        }
        database.insertOrThrow("bhobk", null, values)
    }

    private fun hasEntry(database: SQLiteDatabase, hash: Long, vmove: Int): Boolean {
        val keyExpr = if (hash < 0) "cast(vkey as double) = ?" else "cast(vkey as integer) = ?"
        val keyArg = if (hash < 0) java.lang.Double.longBitsToDouble(hash).toString() else hash.toString()
        val cursor = database.query(
            "bhobk",
            arrayOf("vmove"),
            "$keyExpr AND vmove = ? AND vvalid = 1",
            arrayOf(keyArg, vmove.toString()),
            null,
            null,
            null,
            "1"
        )
        cursor.use { return it.moveToFirst() }
    }

    fun close() {
        db?.close()
        db = null
    }
}
