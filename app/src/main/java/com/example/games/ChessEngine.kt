package com.example.games

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Serializable
enum class ChessGameResult {
    ONGOING,
    WHITE_WIN_CHECKMATE,
    BLACK_WIN_CHECKMATE,
    DRAW_STALEMATE,
    DRAW_INSUFFICIENT_MATERIAL,
    DRAW_FIFTY_MOVE,
    DRAW_THREEFOLD_REPETITION
}

@Serializable
data class ChessMove(
    val fromSq: Int,
    val toSq: Int,
    val promotionType: Int = 0, // 0 = none, or QUEEN(5), ROOK(4), BISHOP(3), KNIGHT(2)
    val isCapture: Boolean = false,
    val isCastleKingSide: Boolean = false,
    val isCastleQueenSide: Boolean = false,
    val isEnPassant: Boolean = false
)

@Serializable
data class ChessState(
    val board: List<Int> = ChessEngine.initialBoard(),
    val currentTurnColor: Int = ChessEngine.WHITE,
    val whiteCastleK: Boolean = true,
    val whiteCastleQ: Boolean = true,
    val blackCastleK: Boolean = true,
    val blackCastleQ: Boolean = true,
    val enPassantTargetSq: Int = -1,
    val halfMoveClock: Int = 0,
    val fullMoveNumber: Int = 1,
    val result: ChessGameResult = ChessGameResult.ONGOING,
    val inCheckColor: Int = 0,
    val lastMoveFrom: Int = -1,
    val lastMoveTo: Int = -1,
    val lastMoveWasCapture: Boolean = false,
    val lastMoveWasCastle: Boolean = false,
    val lastMoveNonce: Int = 0,
    val capturedByWhite: List<Int> = emptyList(),
    val capturedByBlack: List<Int> = emptyList(),
    val positionCounts: Map<String, Int> = emptyMap(),
    val moveHistorySan: List<String> = emptyList(),
    val whiteScore: Int = 0,
    val blackScore: Int = 0,
    val draws: Int = 0,
    val roundNumber: Int = 1,
    val statusText: String = "نوبت مهره سفید"
)

@Serializable
data class ChessActionPayload(
    val type: String, // MOVE, NEXT_ROUND, RESET_MATCH
    val fromSq: Int = -1,
    val toSq: Int = -1,
    val promotionType: Int = 0
)

/**
 * Official FIDE Chess (شطرنج استاندارد) rules engine:
 * - Full legal move generation with self-check filtering
 * - Castling (O-O, O-O-O) checking empty path & non-attacked transit squares
 * - En passant & 4-choice Pawn promotion (Queen, Rook, Bishop, Knight)
 * - Checkmate, Stalemate, 50-move rule, Insufficient Material, and Threefold Repetition
 * - Alpha-Beta depth-3 tactical AI bot with Piece-Square Tables
 *
 * Coordinate convention:
 * - sq = rank * 8 + file, where rank 0 = Rank 1 (White home), rank 7 = Rank 8 (Black home), file 0..7 = a..h.
 */
object ChessEngine {

    const val EMPTY = 0
    const val WHITE = 1
    const val BLACK = -1

    const val PAWN = 1
    const val KNIGHT = 2
    const val BISHOP = 3
    const val ROOK = 4
    const val QUEEN = 5
    const val KING = 6

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeState(state: ChessState): String = json.encodeToString(state)
    fun decodeState(raw: String): ChessState? = runCatching {
        json.decodeFromString<ChessState>(raw)
    }.getOrNull()

    fun encodeAction(action: ChessActionPayload): String = json.encodeToString(action)
    fun decodeAction(raw: String): ChessActionPayload? = runCatching {
        json.decodeFromString<ChessActionPayload>(raw)
    }.getOrNull()

    fun fileOf(sq: Int): Int = sq and 7
    fun rankOf(sq: Int): Int = sq ushr 3
    fun squareOf(file: Int, rank: Int): Int = (rank shl 3) or file
    fun pieceColor(piece: Int): Int = if (piece > 0) WHITE else if (piece < 0) BLACK else 0
    fun pieceType(piece: Int): Int = abs(piece)

    fun colorNameFa(color: Int): String = if (color == WHITE) "سفید" else "مشکی"

    fun pieceValue(type: Int): Int = when (type) {
        PAWN -> 1
        KNIGHT -> 3
        BISHOP -> 3
        ROOK -> 5
        QUEEN -> 9
        else -> 0
    }

    fun initialBoard(): List<Int> {
        val b = IntArray(64)
        val backRank = intArrayOf(ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK)
        for (f in 0..7) {
            b[squareOf(f, 0)] = backRank[f] * WHITE
            b[squareOf(f, 1)] = PAWN * WHITE
            b[squareOf(f, 6)] = PAWN * BLACK
            b[squareOf(f, 7)] = backRank[f] * BLACK
        }
        return b.toList()
    }

    fun createInitialState(
        whiteScore: Int = 0,
        blackScore: Int = 0,
        draws: Int = 0,
        roundNumber: Int = 1
    ): ChessState {
        val base = ChessState(
            board = initialBoard(),
            whiteScore = whiteScore,
            blackScore = blackScore,
            draws = draws,
            roundNumber = roundNumber
        )
        val key = positionKey(base)
        return base.copy(positionCounts = mapOf(key to 1))
    }

    fun nextRound(prev: ChessState): ChessState = createInitialState(
        whiteScore = prev.whiteScore,
        blackScore = prev.blackScore,
        draws = prev.draws,
        roundNumber = prev.roundNumber + 1
    )

    fun resetMatch(): ChessState = createInitialState()

    fun findKingSquare(board: List<Int>, color: Int): Int {
        val target = KING * color
        for (sq in 0 until 64) {
            if (board[sq] == target) return sq
        }
        return -1
    }

    fun isSquareAttacked(board: List<Int>, sq: Int, byColor: Int): Boolean {
        val f = fileOf(sq)
        val r = rankOf(sq)

        // 1. Pawn attacks
        val pawnSourceRank = r - byColor
        if (pawnSourceRank in 0..7) {
            val pawn = PAWN * byColor
            if (f - 1 >= 0 && board[squareOf(f - 1, pawnSourceRank)] == pawn) return true
            if (f + 1 <= 7 && board[squareOf(f + 1, pawnSourceRank)] == pawn) return true
        }

        // 2. Knight attacks
        val knight = KNIGHT * byColor
        val kOffsets = arrayOf(
            intArrayOf(-2, -1), intArrayOf(-2, 1), intArrayOf(-1, -2), intArrayOf(-1, 2),
            intArrayOf(1, -2), intArrayOf(1, 2), intArrayOf(2, -1), intArrayOf(2, 1)
        )
        for (o in kOffsets) {
            val nf = f + o[0]
            val nr = r + o[1]
            if (nf in 0..7 && nr in 0..7 && board[squareOf(nf, nr)] == knight) return true
        }

        // 3. King adjacent attacks
        val king = KING * byColor
        for (df in -1..1) {
            for (dr in -1..1) {
                if (df == 0 && dr == 0) continue
                val nf = f + df
                val nr = r + dr
                if (nf in 0..7 && nr in 0..7 && board[squareOf(nf, nr)] == king) return true
            }
        }

        // 4. Orthogonal sliding rays (Rook / Queen)
        val rook = ROOK * byColor
        val queen = QUEEN * byColor
        val orthoDirs = arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1))
        for (d in orthoDirs) {
            var nf = f + d[0]
            var nr = r + d[1]
            while (nf in 0..7 && nr in 0..7) {
                val p = board[squareOf(nf, nr)]
                if (p != EMPTY) {
                    if (p == rook || p == queen) return true
                    break
                }
                nf += d[0]
                nr += d[1]
            }
        }

        // 5. Diagonal sliding rays (Bishop / Queen)
        val bishop = BISHOP * byColor
        val diagDirs = arrayOf(intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1), intArrayOf(-1, -1))
        for (d in diagDirs) {
            var nf = f + d[0]
            var nr = r + d[1]
            while (nf in 0..7 && nr in 0..7) {
                val p = board[squareOf(nf, nr)]
                if (p != EMPTY) {
                    if (p == bishop || p == queen) return true
                    break
                }
                nf += d[0]
                nr += d[1]
            }
        }

        return false
    }

    fun isInCheck(board: List<Int>, color: Int): Boolean {
        val kSq = findKingSquare(board, color)
        if (kSq < 0) return false
        return isSquareAttacked(board, kSq, -color)
    }

    fun legalMoves(state: ChessState): List<ChessMove> {
        if (state.result != ChessGameResult.ONGOING) return emptyList()
        val color = state.currentTurnColor
        val pseudo = generatePseudoMoves(state, color)
        val legal = ArrayList<ChessMove>(pseudo.size)
        for (m in pseudo) {
            val nextBoard = applyBoardMove(state.board, m, color)
            if (!isInCheck(nextBoard, color)) {
                legal += m
            }
        }
        return legal
    }

    fun legalMovesFrom(state: ChessState, fromSq: Int): List<ChessMove> =
        legalMoves(state).filter { it.fromSq == fromSq }

    fun applyMove(
        state: ChessState,
        fromSq: Int,
        toSq: Int,
        promotionType: Int = QUEEN
    ): ChessState {
        if (state.result != ChessGameResult.ONGOING) return state
        val candidates = legalMoves(state).filter { it.fromSq == fromSq && it.toSq == toSq }
        if (candidates.isEmpty()) return state

        val chosen = if (candidates.size > 1) {
            val promo = promotionType.takeIf { it in intArrayOf(QUEEN, ROOK, BISHOP, KNIGHT) } ?: QUEEN
            candidates.firstOrNull { it.promotionType == promo } ?: candidates.first()
        } else {
            candidates.first()
        }

        val color = state.currentTurnColor
        val movingPieceType = pieceType(state.board[chosen.fromSq])
        val capturedPiece = when {
            chosen.isEnPassant -> PAWN * (-color)
            chosen.isCapture -> state.board[chosen.toSq]
            else -> EMPTY
        }

        val nextBoard = applyBoardMove(state.board, chosen, color)

        // Castling rights updates
        var wk = state.whiteCastleK
        var wq = state.whiteCastleQ
        var bk = state.blackCastleK
        var bq = state.blackCastleQ

        if (color == WHITE && movingPieceType == KING) {
            wk = false
            wq = false
        } else if (color == BLACK && movingPieceType == KING) {
            bk = false
            bq = false
        }
        if (chosen.fromSq == squareOf(7, 0) || chosen.toSq == squareOf(7, 0)) wk = false
        if (chosen.fromSq == squareOf(0, 0) || chosen.toSq == squareOf(0, 0)) wq = false
        if (chosen.fromSq == squareOf(7, 7) || chosen.toSq == squareOf(7, 7)) bk = false
        if (chosen.fromSq == squareOf(0, 7) || chosen.toSq == squareOf(0, 7)) bq = false

        // En passant square
        val nextEnPassant = if (movingPieceType == PAWN && abs(rankOf(chosen.toSq) - rankOf(chosen.fromSq)) == 2) {
            squareOf(fileOf(chosen.fromSq), (rankOf(chosen.fromSq) + rankOf(chosen.toSq)) / 2)
        } else {
            -1
        }

        val nextHalfMove = if (movingPieceType == PAWN || capturedPiece != EMPTY) 0 else state.halfMoveClock + 1
        val nextFullMove = if (color == BLACK) state.fullMoveNumber + 1 else state.fullMoveNumber
        val nextColor = -color

        val nextCapWhite = if (color == WHITE && capturedPiece != EMPTY) {
            state.capturedByWhite + pieceType(capturedPiece)
        } else state.capturedByWhite
        val nextCapBlack = if (color == BLACK && capturedPiece != EMPTY) {
            state.capturedByBlack + pieceType(capturedPiece)
        } else state.capturedByBlack

        val opponentInCheck = isInCheck(nextBoard, nextColor)

        val preliminary = state.copy(
            board = nextBoard,
            currentTurnColor = nextColor,
            whiteCastleK = wk,
            whiteCastleQ = wq,
            blackCastleK = bk,
            blackCastleQ = bq,
            enPassantTargetSq = nextEnPassant,
            halfMoveClock = nextHalfMove,
            fullMoveNumber = nextFullMove,
            inCheckColor = if (opponentInCheck) nextColor else 0,
            lastMoveFrom = chosen.fromSq,
            lastMoveTo = chosen.toSq,
            lastMoveWasCapture = capturedPiece != EMPTY,
            lastMoveWasCastle = chosen.isCastleKingSide || chosen.isCastleQueenSide,
            lastMoveNonce = state.lastMoveNonce + 1,
            capturedByWhite = nextCapWhite,
            capturedByBlack = nextCapBlack
        )

        val posKey = positionKey(preliminary)
        val newCounts = state.positionCounts.toMutableMap()
        val repCount = (newCounts[posKey] ?: 0) + 1
        newCounts[posKey] = repCount

        val nextLegal = legalMoves(preliminary)
        val finalResult = when {
            nextLegal.isEmpty() && opponentInCheck -> {
                if (color == WHITE) ChessGameResult.WHITE_WIN_CHECKMATE else ChessGameResult.BLACK_WIN_CHECKMATE
            }
            nextLegal.isEmpty() -> ChessGameResult.DRAW_STALEMATE
            isInsufficientMaterial(nextBoard) -> ChessGameResult.DRAW_INSUFFICIENT_MATERIAL
            nextHalfMove >= 100 -> ChessGameResult.DRAW_FIFTY_MOVE
            repCount >= 3 -> ChessGameResult.DRAW_THREEFOLD_REPETITION
            else -> ChessGameResult.ONGOING
        }

        val san = formatNotation(chosen, movingPieceType, opponentInCheck, finalResult)
        val wScore = if (finalResult == ChessGameResult.WHITE_WIN_CHECKMATE) state.whiteScore + 1 else state.whiteScore
        val bScore = if (finalResult == ChessGameResult.BLACK_WIN_CHECKMATE) state.blackScore + 1 else state.blackScore
        val dCount = if (finalResult != ChessGameResult.ONGOING &&
            finalResult != ChessGameResult.WHITE_WIN_CHECKMATE &&
            finalResult != ChessGameResult.BLACK_WIN_CHECKMATE
        ) state.draws + 1 else state.draws

        val banner = when (finalResult) {
            ChessGameResult.WHITE_WIN_CHECKMATE -> "کیش و مات! سفید برنده شد"
            ChessGameResult.BLACK_WIN_CHECKMATE -> "کیش و مات! مشکی برنده شد"
            ChessGameResult.DRAW_STALEMATE -> "تساوی (پات)"
            ChessGameResult.DRAW_INSUFFICIENT_MATERIAL -> "تساوی (کمبود مهره برای مات)"
            ChessGameResult.DRAW_FIFTY_MOVE -> "تساوی (قانون ۵۰ حرکت)"
            ChessGameResult.DRAW_THREEFOLD_REPETITION -> "تساوی (تکرار سه‌باره)"
            ChessGameResult.ONGOING -> if (opponentInCheck) {
                "کیش! نوبت ${colorNameFa(nextColor)}"
            } else {
                "نوبت مهره ${colorNameFa(nextColor)}"
            }
        }

        return preliminary.copy(
            result = finalResult,
            positionCounts = newCounts,
            moveHistorySan = state.moveHistorySan + san,
            whiteScore = wScore,
            blackScore = bScore,
            draws = dCount,
            statusText = banner
        )
    }

    fun isInsufficientMaterial(board: List<Int>): Boolean {
        var whiteBishops = 0
        var blackBishops = 0
        var whiteKnights = 0
        var blackKnights = 0
        var whiteBishopSqColor = -1
        var blackBishopSqColor = -1

        for (sq in 0 until 64) {
            val p = board[sq]
            if (p == EMPTY) continue
            val t = pieceType(p)
            if (t == PAWN || t == ROOK || t == QUEEN) return false
            if (t == BISHOP) {
                val sqCol = (fileOf(sq) + rankOf(sq)) and 1
                if (p > 0) {
                    whiteBishops++
                    whiteBishopSqColor = sqCol
                } else {
                    blackBishops++
                    blackBishopSqColor = sqCol
                }
            } else if (t == KNIGHT) {
                if (p > 0) whiteKnights++ else blackKnights++
            }
        }

        val whiteMinor = whiteBishops + whiteKnights
        val blackMinor = blackBishops + blackKnights
        if (whiteMinor == 0 && blackMinor == 0) return true
        if ((whiteMinor == 1 && blackMinor == 0) || (blackMinor == 1 && whiteMinor == 0)) return true
        if (whiteBishops == 1 && blackBishops == 1 && whiteKnights == 0 && blackKnights == 0 &&
            whiteBishopSqColor == blackBishopSqColor
        ) {
            return true
        }
        return false
    }

    fun chooseBestMove(state: ChessState, depth: Int = 3): ChessMove? {
        if (state.result != ChessGameResult.ONGOING) return null
        val moves = orderMoves(state, legalMoves(state))
        if (moves.isEmpty()) return null
        if (moves.size == 1) return moves.first()

        val color = state.currentTurnColor
        var bestMove = moves.first()
        var bestScore = Int.MIN_VALUE / 2
        var alpha = Int.MIN_VALUE / 2
        val beta = Int.MAX_VALUE / 2

        for (m in moves) {
            val next = applyMoveFastForSearch(state, m)
            val score = -negamax(next, depth - 1, -beta, -alpha, -color)
            if (score > bestScore) {
                bestScore = score
                bestMove = m
            }
            if (score > alpha) alpha = score
        }
        return bestMove
    }

    private fun negamax(
        state: ChessState,
        depth: Int,
        alphaInit: Int,
        beta: Int,
        color: Int
    ): Int {
        val legal = legalMoves(state)
        if (legal.isEmpty()) {
            return if (isInCheck(state.board, color)) {
                -100_000 - depth * 100
            } else {
                0
            }
        }
        if (state.halfMoveClock >= 100 || isInsufficientMaterial(state.board)) return 0
        if (depth <= 0) return evaluateBoard(state.board, color)

        var alpha = alphaInit
        var best = Int.MIN_VALUE / 2
        val ordered = orderMoves(state, legal)
        for (m in ordered) {
            val next = applyMoveFastForSearch(state, m)
            val score = -negamax(next, depth - 1, -beta, -alpha, -color)
            if (score > best) best = score
            if (best > alpha) alpha = best
            if (alpha >= beta) break
        }
        return best
    }

    private fun orderMoves(state: ChessState, moves: List<ChessMove>): List<ChessMove> {
        return moves.sortedByDescending { m ->
            var s = 0
            if (m.promotionType != 0) s += 900 + m.promotionType * 50
            if (m.isCapture) {
                val victim = if (m.isEnPassant) PAWN else pieceType(state.board[m.toSq])
                val attacker = pieceType(state.board[m.fromSq])
                s += 300 + victim * 40 - attacker * 4
            }
            if (m.isCastleKingSide || m.isCastleQueenSide) s += 80
            s
        }
    }

    private fun evaluateBoard(board: List<Int>, perspectiveColor: Int): Int {
        var scoreWhite = 0
        for (sq in 0 until 64) {
            val p = board[sq]
            if (p == EMPTY) continue
            val isW = p > 0
            val t = pieceType(p)
            val baseVal = when (t) {
                PAWN -> 100
                KNIGHT -> 320
                BISHOP -> 335
                ROOK -> 500
                QUEEN -> 900
                KING -> 20000
                else -> 0
            }
            val rForWhite = if (isW) rankOf(sq) else 7 - rankOf(sq)
            val f = fileOf(sq)
            val centerBonus = (3.5f - abs(f - 3.5f)) * 4f + (3.5f - abs(rForWhite - 3.5f)) * 3f
            val positional = when (t) {
                PAWN -> rForWhite * 10 + (if (f in 2..5 && rForWhite in 2..4) 16 else 0)
                KNIGHT -> (centerBonus * 1.9f).toInt()
                BISHOP -> (centerBonus * 1.3f).toInt()
                ROOK -> if (rForWhite == 6) 22 else 0
                QUEEN -> (centerBonus * 0.6f).toInt()
                KING -> if (rForWhite == 0 && (f <= 2 || f >= 6)) 28 else if (rForWhite >= 2) -25 else 0
                else -> 0
            }
            val total = baseVal + positional
            if (isW) scoreWhite += total else scoreWhite -= total
        }
        return scoreWhite * perspectiveColor
    }

    private fun applyMoveFastForSearch(state: ChessState, m: ChessMove): ChessState {
        val color = state.currentTurnColor
        val movingType = pieceType(state.board[m.fromSq])
        val nextBoard = applyBoardMove(state.board, m, color)
        var wk = state.whiteCastleK
        var wq = state.whiteCastleQ
        var bk = state.blackCastleK
        var bq = state.blackCastleQ
        if (color == WHITE && movingType == KING) {
            wk = false; wq = false
        } else if (color == BLACK && movingType == KING) {
            bk = false; bq = false
        }
        if (m.fromSq == 7 || m.toSq == 7) wk = false
        if (m.fromSq == 0 || m.toSq == 0) wq = false
        if (m.fromSq == 63 || m.toSq == 63) bk = false
        if (m.fromSq == 56 || m.toSq == 56) bq = false

        val nextEp = if (movingType == PAWN && abs(rankOf(m.toSq) - rankOf(m.fromSq)) == 2) {
            squareOf(fileOf(m.fromSq), (rankOf(m.fromSq) + rankOf(m.toSq)) / 2)
        } else -1

        return state.copy(
            board = nextBoard,
            currentTurnColor = -color,
            whiteCastleK = wk,
            whiteCastleQ = wq,
            blackCastleK = bk,
            blackCastleQ = bq,
            enPassantTargetSq = nextEp,
            halfMoveClock = if (movingType == PAWN || m.isCapture) 0 else state.halfMoveClock + 1
        )
    }

    private fun generatePseudoMoves(state: ChessState, color: Int): List<ChessMove> {
        val board = state.board
        val out = ArrayList<ChessMove>(40)

        for (sq in 0 until 64) {
            val p = board[sq]
            if (pieceColor(p) != color) continue
            val f = fileOf(sq)
            val r = rankOf(sq)
            when (pieceType(p)) {
                PAWN -> {
                    val forwardRank = r + color
                    val promoRank = if (color == WHITE) 7 else 0
                    val startRank = if (color == WHITE) 1 else 6

                    // Forward 1 & 2
                    if (forwardRank in 0..7) {
                        val oneSq = squareOf(f, forwardRank)
                        if (board[oneSq] == EMPTY) {
                            if (forwardRank == promoRank) {
                                intArrayOf(QUEEN, ROOK, BISHOP, KNIGHT).forEach { pt ->
                                    out += ChessMove(sq, oneSq, promotionType = pt)
                                }
                            } else {
                                out += ChessMove(sq, oneSq)
                                if (r == startRank) {
                                    val twoSq = squareOf(f, r + color * 2)
                                    if (board[twoSq] == EMPTY) {
                                        out += ChessMove(sq, twoSq)
                                    }
                                }
                            }
                        }

                        // Diagonal captures & En passant
                        for (df in intArrayOf(-1, 1)) {
                            val cf = f + df
                            if (cf !in 0..7) continue
                            val capSq = squareOf(cf, forwardRank)
                            if (pieceColor(board[capSq]) == -color) {
                                if (forwardRank == promoRank) {
                                    intArrayOf(QUEEN, ROOK, BISHOP, KNIGHT).forEach { pt ->
                                        out += ChessMove(sq, capSq, promotionType = pt, isCapture = true)
                                    }
                                } else {
                                    out += ChessMove(sq, capSq, isCapture = true)
                                }
                            } else if (capSq == state.enPassantTargetSq) {
                                val adjPawnSq = squareOf(cf, r)
                                if (board[adjPawnSq] == PAWN * (-color)) {
                                    out += ChessMove(sq, capSq, isCapture = true, isEnPassant = true)
                                }
                            }
                        }
                    }
                }

                KNIGHT -> {
                    val jumps = arrayOf(
                        intArrayOf(-2, -1), intArrayOf(-2, 1), intArrayOf(-1, -2), intArrayOf(-1, 2),
                        intArrayOf(1, -2), intArrayOf(1, 2), intArrayOf(2, -1), intArrayOf(2, 1)
                    )
                    for (j in jumps) {
                        val nf = f + j[0]
                        val nr = r + j[1]
                        if (nf !in 0..7 || nr !in 0..7) continue
                        val targetSq = squareOf(nf, nr)
                        val tCol = pieceColor(board[targetSq])
                        if (tCol != color) {
                            out += ChessMove(sq, targetSq, isCapture = tCol == -color)
                        }
                    }
                }

                BISHOP, ROOK, QUEEN -> {
                    val dirs = when (pieceType(p)) {
                        BISHOP -> arrayOf(intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1), intArrayOf(-1, -1))
                        ROOK -> arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1))
                        else -> arrayOf(
                            intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1), intArrayOf(-1, -1),
                            intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1)
                        )
                    }
                    for (d in dirs) {
                        var nf = f + d[0]
                        var nr = r + d[1]
                        while (nf in 0..7 && nr in 0..7) {
                            val targetSq = squareOf(nf, nr)
                            val tCol = pieceColor(board[targetSq])
                            if (tCol == EMPTY) {
                                out += ChessMove(sq, targetSq)
                            } else {
                                if (tCol == -color) {
                                    out += ChessMove(sq, targetSq, isCapture = true)
                                }
                                break
                            }
                            nf += d[0]
                            nr += d[1]
                        }
                    }
                }

                KING -> {
                    for (df in -1..1) {
                        for (dr in -1..1) {
                            if (df == 0 && dr == 0) continue
                            val nf = f + df
                            val nr = r + dr
                            if (nf !in 0..7 || nr !in 0..7) continue
                            val targetSq = squareOf(nf, nr)
                            val tCol = pieceColor(board[targetSq])
                            if (tCol != color) {
                                out += ChessMove(sq, targetSq, isCapture = tCol == -color)
                            }
                        }
                    }

                    // Castling checks
                    val homeRank = if (color == WHITE) 0 else 7
                    if (sq == squareOf(4, homeRank) && !isSquareAttacked(board, sq, -color)) {
                        val canK = if (color == WHITE) state.whiteCastleK else state.blackCastleK
                        if (canK &&
                            board[squareOf(7, homeRank)] == ROOK * color &&
                            board[squareOf(5, homeRank)] == EMPTY &&
                            board[squareOf(6, homeRank)] == EMPTY &&
                            !isSquareAttacked(board, squareOf(5, homeRank), -color) &&
                            !isSquareAttacked(board, squareOf(6, homeRank), -color)
                        ) {
                            out += ChessMove(sq, squareOf(6, homeRank), isCastleKingSide = true)
                        }

                        val canQ = if (color == WHITE) state.whiteCastleQ else state.blackCastleQ
                        if (canQ &&
                            board[squareOf(0, homeRank)] == ROOK * color &&
                            board[squareOf(3, homeRank)] == EMPTY &&
                            board[squareOf(2, homeRank)] == EMPTY &&
                            board[squareOf(1, homeRank)] == EMPTY &&
                            !isSquareAttacked(board, squareOf(3, homeRank), -color) &&
                            !isSquareAttacked(board, squareOf(2, homeRank), -color)
                        ) {
                            out += ChessMove(sq, squareOf(2, homeRank), isCastleQueenSide = true)
                        }
                    }
                }
            }
        }
        return out
    }

    private fun applyBoardMove(board: List<Int>, move: ChessMove, color: Int): List<Int> {
        val next = board.toMutableList()
        val piece = next[move.fromSq]
        next[move.fromSq] = EMPTY

        if (move.isEnPassant) {
            val capSq = squareOf(fileOf(move.toSq), rankOf(move.fromSq))
            next[capSq] = EMPTY
        }

        if (move.isCastleKingSide) {
            val r = rankOf(move.fromSq)
            next[squareOf(5, r)] = next[squareOf(7, r)]
            next[squareOf(7, r)] = EMPTY
        } else if (move.isCastleQueenSide) {
            val r = rankOf(move.fromSq)
            next[squareOf(3, r)] = next[squareOf(0, r)]
            next[squareOf(0, r)] = EMPTY
        }

        next[move.toSq] = if (move.promotionType != 0) move.promotionType * color else piece
        return next
    }

    private fun positionKey(state: ChessState): String {
        val sb = StringBuilder(80)
        for (p in state.board) sb.append(p).append(',')
        sb.append(state.currentTurnColor).append('|')
        sb.append(if (state.whiteCastleK) 'K' else '-')
        sb.append(if (state.whiteCastleQ) 'Q' else '-')
        sb.append(if (state.blackCastleK) 'k' else '-')
        sb.append(if (state.blackCastleQ) 'q' else '-')
        sb.append('|').append(state.enPassantTargetSq)
        return sb.toString()
    }

    private fun formatNotation(
        move: ChessMove,
        pieceType: Int,
        isCheck: Boolean,
        result: ChessGameResult
    ): String {
        if (move.isCastleKingSide) return addSuffix("O-O", isCheck, result)
        if (move.isCastleQueenSide) return addSuffix("O-O-O", isCheck, result)
        val pieceLetter = when (pieceType) {
            KNIGHT -> "N"
            BISHOP -> "B"
            ROOK -> "R"
            QUEEN -> "Q"
            KING -> "K"
            else -> ""
        }
        val fromFile = ('a' + fileOf(move.fromSq))
        val toAlg = "${'a' + fileOf(move.toSq)}${rankOf(move.toSq) + 1}"
        val promoSuffix = when (move.promotionType) {
            QUEEN -> "=Q"
            ROOK -> "=R"
            BISHOP -> "=B"
            KNIGHT -> "=N"
            else -> ""
        }
        val cap = if (move.isCapture) "x" else ""
        val core = if (pieceType == PAWN && move.isCapture) "$fromFile$cap$toAlg$promoSuffix"
        else "$pieceLetter$cap$toAlg$promoSuffix"
        return addSuffix(core, isCheck, result)
    }

    private fun addSuffix(base: String, isCheck: Boolean, result: ChessGameResult): String = when {
        result == ChessGameResult.WHITE_WIN_CHECKMATE || result == ChessGameResult.BLACK_WIN_CHECKMATE -> "$base#"
        isCheck -> "$base+"
        else -> base
    }
}
