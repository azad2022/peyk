package com.example.games

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class TicTacToeActionPayload(
    val type: String, // "MOVE", "RESET", "GRID_SIZE"
    val index: Int = -1,
    val gridSize: Int = 3
)

@Serializable
data class TicTacToeState(
    val gridSize: Int = 3,
    val board: List<String> = List(9) { "" }, // "", "X", "O"
    val currentTurnSymbol: String = "X",
    val winnerSymbol: String = "", // "", "X", "O", "DRAW"
    val winningLine: List<Int> = emptyList(),
    val xScore: Int = 0,
    val oScore: Int = 0,
    val draws: Int = 0,
    val roundNumber: Int = 1
)

object TicTacToeEngine {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun initialState(
        gridSize: Int = 3,
        xScore: Int = 0,
        oScore: Int = 0,
        draws: Int = 0,
        roundNumber: Int = 1
    ): TicTacToeState {
        val safeSize = if (gridSize == 4) 4 else 3
        val startingSymbol = if (roundNumber % 2 == 1) "X" else "O"
        return TicTacToeState(
            gridSize = safeSize,
            board = List(safeSize * safeSize) { "" },
            currentTurnSymbol = startingSymbol,
            xScore = xScore,
            oScore = oScore,
            draws = draws,
            roundNumber = roundNumber
        )
    }

    fun applyMove(state: TicTacToeState, index: Int, expectedSymbol: String? = null): TicTacToeState {
        if (state.winnerSymbol.isNotEmpty()) return state
        if (index !in state.board.indices) return state
        if (state.board[index].isNotEmpty()) return state
        if (expectedSymbol != null && expectedSymbol != state.currentTurnSymbol) return state

        val nextBoard = state.board.toMutableList()
        nextBoard[index] = state.currentTurnSymbol
        val winLine = findWinningLine(nextBoard, state.gridSize, state.currentTurnSymbol)

        return if (winLine != null) {
            state.copy(
                board = nextBoard,
                winnerSymbol = state.currentTurnSymbol,
                winningLine = winLine,
                xScore = if (state.currentTurnSymbol == "X") state.xScore + 1 else state.xScore,
                oScore = if (state.currentTurnSymbol == "O") state.oScore + 1 else state.oScore
            )
        } else if (nextBoard.none { it.isEmpty() }) {
            state.copy(
                board = nextBoard,
                winnerSymbol = "DRAW",
                winningLine = emptyList(),
                draws = state.draws + 1
            )
        } else {
            state.copy(
                board = nextBoard,
                currentTurnSymbol = if (state.currentTurnSymbol == "X") "O" else "X"
            )
        }
    }

    fun nextRound(state: TicTacToeState): TicTacToeState {
        return initialState(
            gridSize = state.gridSize,
            xScore = state.xScore,
            oScore = state.oScore,
            draws = state.draws,
            roundNumber = state.roundNumber + 1
        )
    }

    fun changeGridSize(state: TicTacToeState, newGridSize: Int): TicTacToeState {
        return initialState(
            gridSize = newGridSize,
            xScore = state.xScore,
            oScore = state.oScore,
            draws = state.draws,
            roundNumber = state.roundNumber
        )
    }

    fun chooseBotMove(state: TicTacToeState, botSymbol: String = "O"): Int {
        if (state.winnerSymbol.isNotEmpty()) return -1
        val emptyIndices = state.board.mapIndexedNotNull { i, v -> if (v.isEmpty()) i else null }
        if (emptyIndices.isEmpty()) return -1

        val humanSymbol = if (botSymbol == "X") "O" else "X"

        // Immediate winning move
        emptyIndices.forEach { idx ->
            val test = state.board.toMutableList().apply { this[idx] = botSymbol }
            if (findWinningLine(test, state.gridSize, botSymbol) != null) return idx
        }
        // Immediate block move
        emptyIndices.forEach { idx ->
            val test = state.board.toMutableList().apply { this[idx] = humanSymbol }
            if (findWinningLine(test, state.gridSize, humanSymbol) != null) return idx
        }

        if (state.gridSize == 3) {
            var bestScore = Int.MIN_VALUE
            var bestMove = emptyIndices.first()
            for (idx in emptyIndices) {
                val next = state.board.toMutableList().apply { this[idx] = botSymbol }
                val score = minimax3x3(next, depth = 0, isMaximizing = false, botSymbol = botSymbol, humanSymbol = humanSymbol)
                if (score > bestScore) {
                    bestScore = score
                    bestMove = idx
                }
            }
            return bestMove
        }

        // 4x4 heuristic: center cells first, then corners, then first available
        val centerIndices = listOf(5, 6, 9, 10)
        centerIndices.firstOrNull { it in emptyIndices }?.let { return it }
        val cornerIndices = listOf(0, 3, 12, 15)
        cornerIndices.firstOrNull { it in emptyIndices }?.let { return it }
        return emptyIndices.first()
    }

    private fun minimax3x3(
        board: MutableList<String>,
        depth: Int,
        isMaximizing: Boolean,
        botSymbol: String,
        humanSymbol: String
    ): Int {
        if (findWinningLine(board, 3, botSymbol) != null) return 10 - depth
        if (findWinningLine(board, 3, humanSymbol) != null) return depth - 10
        if (board.none { it.isEmpty() }) return 0

        return if (isMaximizing) {
            var best = Int.MIN_VALUE
            for (i in board.indices) {
                if (board[i].isEmpty()) {
                    board[i] = botSymbol
                    best = maxOf(best, minimax3x3(board, depth + 1, false, botSymbol, humanSymbol))
                    board[i] = ""
                }
            }
            best
        } else {
            var best = Int.MAX_VALUE
            for (i in board.indices) {
                if (board[i].isEmpty()) {
                    board[i] = humanSymbol
                    best = minOf(best, minimax3x3(board, depth + 1, true, botSymbol, humanSymbol))
                    board[i] = ""
                }
            }
            best
        }
    }

    fun findWinningLine(board: List<String>, gridSize: Int, symbol: String): List<Int>? {
        val winLen = gridSize
        // Rows
        for (r in 0 until gridSize) {
            val rowIndices = (0 until winLen).map { c -> r * gridSize + c }
            if (rowIndices.all { board[it] == symbol }) return rowIndices
        }
        // Columns
        for (c in 0 until gridSize) {
            val colIndices = (0 until winLen).map { r -> r * gridSize + c }
            if (colIndices.all { board[it] == symbol }) return colIndices
        }
        // Main diagonal
        val diag1 = (0 until winLen).map { i -> i * gridSize + i }
        if (diag1.all { board[it] == symbol }) return diag1
        // Anti-diagonal
        val diag2 = (0 until winLen).map { i -> i * gridSize + (gridSize - 1 - i) }
        if (diag2.all { board[it] == symbol }) return diag2
        return null
    }

    fun encodeState(state: TicTacToeState): String = json.encodeToString(state)
    fun decodeState(raw: String): TicTacToeState? = runCatching {
        json.decodeFromString<TicTacToeState>(raw)
    }.getOrNull()

    fun encodeAction(action: TicTacToeActionPayload): String = json.encodeToString(action)
    fun decodeAction(raw: String): TicTacToeActionPayload? = runCatching {
        json.decodeFromString<TicTacToeActionPayload>(raw)
    }.getOrNull()
}
