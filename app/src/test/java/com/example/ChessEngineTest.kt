package com.example

import com.example.games.ChessActionPayload
import com.example.games.ChessEngine
import com.example.games.ChessGameResult
import com.example.games.ChessState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessEngineTest {

    private fun sq(alg: String): Int {
        val f = alg[0] - 'a'
        val r = alg[1] - '1'
        return ChessEngine.squareOf(f, r)
    }

    @Test
    fun `initial board has 32 pieces, 20 white opening moves, and clean JSON roundtrip`() {
        val state = ChessEngine.createInitialState()
        assertEquals(ChessGameResult.ONGOING, state.result)
        assertEquals(ChessEngine.WHITE, state.currentTurnColor)
        assertEquals(32, state.board.count { it != ChessEngine.EMPTY })
        assertEquals(ChessEngine.KING * ChessEngine.WHITE, state.board[sq("e1")])
        assertEquals(ChessEngine.KING * ChessEngine.BLACK, state.board[sq("e8")])
        assertEquals(20, ChessEngine.legalMoves(state).size)

        val encoded = ChessEngine.encodeState(state)
        assertEquals(state, ChessEngine.decodeState(encoded))

        val act = ChessActionPayload(type = "MOVE", fromSq = sq("e2"), toSq = sq("e4"), promotionType = 0)
        assertEquals(act, ChessEngine.decodeAction(ChessEngine.encodeAction(act)))
    }

    @Test
    fun `scholars mate detects checkmate, winner score, and # SAN suffix`() {
        var s = ChessEngine.createInitialState()
        s = ChessEngine.applyMove(s, sq("e2"), sq("e4"))
        s = ChessEngine.applyMove(s, sq("e7"), sq("e5"))
        s = ChessEngine.applyMove(s, sq("f1"), sq("c4"))
        s = ChessEngine.applyMove(s, sq("b8"), sq("c6"))
        s = ChessEngine.applyMove(s, sq("d1"), sq("h5"))
        s = ChessEngine.applyMove(s, sq("g8"), sq("f6"))
        s = ChessEngine.applyMove(s, sq("h5"), sq("f7"))

        assertEquals(ChessGameResult.WHITE_WIN_CHECKMATE, s.result)
        assertEquals(ChessEngine.BLACK, s.inCheckColor)
        assertEquals(1, s.whiteScore)
        assertEquals(0, s.blackScore)
        assertTrue(s.moveHistorySan.last().endsWith("#"))
        assertTrue(ChessEngine.legalMoves(s).isEmpty())
    }

    @Test
    fun `stalemate draw detected accurately when king has no legal moves and is not in check`() {
        val board = MutableList(64) { ChessEngine.EMPTY }
        board[sq("a8")] = ChessEngine.KING * ChessEngine.BLACK
        board[sq("b6")] = ChessEngine.QUEEN * ChessEngine.WHITE
        board[sq("c5")] = ChessEngine.KING * ChessEngine.WHITE

        // White plays Qc5? Or Qb6-c7 stalemate trap; actually with Qa8->? Wait: White Kc6, Qb6 -> Qa6/Qb5?
        // Move White Queen from b5 -> b6 while White King is on c6 and Black King is on a8:
        board[sq("b6")] = ChessEngine.EMPTY
        board[sq("b5")] = ChessEngine.QUEEN * ChessEngine.WHITE
        board[sq("c5")] = ChessEngine.EMPTY
        board[sq("c6")] = ChessEngine.KING * ChessEngine.WHITE

        val s0 = ChessState(
            board = board,
            currentTurnColor = ChessEngine.WHITE,
            whiteCastleK = false,
            whiteCastleQ = false,
            blackCastleK = false,
            blackCastleQ = false
        )
        // White plays Qb5 -> b6 (stalemating Black King on a8, since a7/b7/b8 are all covered & a8 is NOT attacked!)
        val sStale = ChessEngine.applyMove(s0, sq("b5"), sq("b6"))
        assertEquals(ChessGameResult.DRAW_STALEMATE, sStale.result)
        assertEquals(0, sStale.inCheckColor)
        assertEquals(1, sStale.draws)
    }

    @Test
    fun `castling works when path is safe and is blocked through attacked transit squares`() {
        val board = MutableList(64) { ChessEngine.EMPTY }
        board[sq("e1")] = ChessEngine.KING * ChessEngine.WHITE
        board[sq("h1")] = ChessEngine.ROOK * ChessEngine.WHITE
        board[sq("a1")] = ChessEngine.ROOK * ChessEngine.WHITE
        board[sq("e8")] = ChessEngine.KING * ChessEngine.BLACK

        val sSafe = ChessState(
            board = board,
            currentTurnColor = ChessEngine.WHITE,
            whiteCastleK = true,
            whiteCastleQ = true,
            blackCastleK = false,
            blackCastleQ = false
        )
        val kingMoves = ChessEngine.legalMovesFrom(sSafe, sq("e1"))
        assertTrue(kingMoves.any { it.toSq == sq("g1") && it.isCastleKingSide })
        assertTrue(kingMoves.any { it.toSq == sq("c1") && it.isCastleQueenSide })

        val afterCastle = ChessEngine.applyMove(sSafe, sq("e1"), sq("g1"))
        assertEquals(ChessEngine.KING * ChessEngine.WHITE, afterCastle.board[sq("g1")])
        assertEquals(ChessEngine.ROOK * ChessEngine.WHITE, afterCastle.board[sq("f1")])
        assertEquals(ChessEngine.EMPTY, afterCastle.board[sq("h1")])
        assertFalse(afterCastle.whiteCastleK)
        assertFalse(afterCastle.whiteCastleQ)

        // Attack f1 with Black Rook on f6 -> king-side castling must be blocked while queen-side remains legal
        val boardAttackedF1 = board.toMutableList()
        boardAttackedF1[sq("f6")] = ChessEngine.ROOK * ChessEngine.BLACK
        val sBlockedK = sSafe.copy(board = boardAttackedF1)
        val movesBlocked = ChessEngine.legalMovesFrom(sBlockedK, sq("e1"))
        assertFalse(movesBlocked.any { it.toSq == sq("g1") })
        assertTrue(movesBlocked.any { it.toSq == sq("c1") && it.isCastleQueenSide })
    }

    @Test
    fun `en passant works normally and rejects horizontal pin exposure`() {
        val board = MutableList(64) { ChessEngine.EMPTY }
        board[sq("e1")] = ChessEngine.KING * ChessEngine.WHITE
        board[sq("e8")] = ChessEngine.KING * ChessEngine.BLACK
        board[sq("e5")] = ChessEngine.PAWN * ChessEngine.WHITE
        board[sq("d7")] = ChessEngine.PAWN * ChessEngine.BLACK

        val s0 = ChessState(
            board = board,
            currentTurnColor = ChessEngine.BLACK,
            whiteCastleK = false,
            whiteCastleQ = false,
            blackCastleK = false,
            blackCastleQ = false
        )
        val afterDouble = ChessEngine.applyMove(s0, sq("d7"), sq("d5"))
        assertEquals(sq("d6"), afterDouble.enPassantTargetSq)

        val epMoves = ChessEngine.legalMovesFrom(afterDouble, sq("e5"))
        assertTrue(epMoves.any { it.toSq == sq("d6") && it.isEnPassant })

        val afterEp = ChessEngine.applyMove(afterDouble, sq("e5"), sq("d6"))
        assertEquals(ChessEngine.PAWN * ChessEngine.WHITE, afterEp.board[sq("d6")])
        assertEquals(ChessEngine.EMPTY, afterEp.board[sq("d5")])
        assertTrue(ChessGameResult.ONGOING == afterEp.result)

        // Horizontal rank-5 pin: White King a5, Black Rook h5 -> e5xd6 would expose King on rank 5!
        val pinnedBoard = afterDouble.board.toMutableList()
        pinnedBoard[sq("e1")] = ChessEngine.EMPTY
        pinnedBoard[sq("a5")] = ChessEngine.KING * ChessEngine.WHITE
        pinnedBoard[sq("h5")] = ChessEngine.ROOK * ChessEngine.BLACK
        val sPinned = afterDouble.copy(board = pinnedBoard)
        val pinnedEpMoves = ChessEngine.legalMovesFrom(sPinned, sq("e5"))
        assertFalse(pinnedEpMoves.any { it.toSq == sq("d6") && it.isEnPassant })
    }

    @Test
    fun `pawn promotion generates all 4 piece options and applies selected piece`() {
        val board = MutableList(64) { ChessEngine.EMPTY }
        board[sq("e1")] = ChessEngine.KING * ChessEngine.WHITE
        board[sq("h8")] = ChessEngine.KING * ChessEngine.BLACK
        board[sq("a7")] = ChessEngine.PAWN * ChessEngine.WHITE

        val s = ChessState(
            board = board,
            currentTurnColor = ChessEngine.WHITE,
            whiteCastleK = false,
            whiteCastleQ = false,
            blackCastleK = false,
            blackCastleQ = false
        )
        val promoMoves = ChessEngine.legalMovesFrom(s, sq("a7")).filter { it.toSq == sq("a8") }
        assertEquals(4, promoMoves.size)
        assertEquals(
            setOf(ChessEngine.QUEEN, ChessEngine.ROOK, ChessEngine.BISHOP, ChessEngine.KNIGHT),
            promoMoves.map { it.promotionType }.toSet()
        )

        val afterKnight = ChessEngine.applyMove(s, sq("a7"), sq("a8"), promotionType = ChessEngine.KNIGHT)
        assertEquals(ChessEngine.KNIGHT * ChessEngine.WHITE, afterKnight.board[sq("a8")])
        assertTrue(afterKnight.moveHistorySan.last().contains("=N"))
    }

    @Test
    fun `insufficient material, fifty move rule, and threefold repetition end game in draw`() {
        val boardKB = MutableList(64) { ChessEngine.EMPTY }
        boardKB[sq("e1")] = ChessEngine.KING * ChessEngine.WHITE
        boardKB[sq("c1")] = ChessEngine.BISHOP * ChessEngine.WHITE
        boardKB[sq("e8")] = ChessEngine.KING * ChessEngine.BLACK
        assertTrue(ChessEngine.isInsufficientMaterial(boardKB))

        // Threefold repetition using Knights Nf3/Ng1 & Nf6/Ng8
        var rep = ChessEngine.createInitialState()
        repeat(2) {
            rep = ChessEngine.applyMove(rep, sq("g1"), sq("f3"))
            rep = ChessEngine.applyMove(rep, sq("g8"), sq("f6"))
            rep = ChessEngine.applyMove(rep, sq("f3"), sq("g1"))
            if (it == 0) {
                rep = ChessEngine.applyMove(rep, sq("f6"), sq("g8"))
            }
        }
        assertEquals(ChessGameResult.ONGOING, rep.result)
        rep = ChessEngine.applyMove(rep, sq("f6"), sq("g8"))
        assertEquals(ChessGameResult.DRAW_THREEFOLD_REPETITION, rep.result)

        // 50-move rule at halfMoveClock == 99
        val s50 = ChessState(
            board = boardKB.toMutableList().also {
                it[sq("a2")] = ChessEngine.ROOK * ChessEngine.WHITE // sufficient material
                it[sq("c1")] = ChessEngine.EMPTY
            },
            halfMoveClock = 99,
            whiteCastleK = false,
            whiteCastleQ = false,
            blackCastleK = false,
            blackCastleQ = false
        )
        val after100 = ChessEngine.applyMove(s50, sq("a2"), sq("a3"))
        assertEquals(ChessGameResult.DRAW_FIFTY_MOVE, after100.result)
    }

    @Test
    fun `ai bot finds forced mate in one`() {
        val board = MutableList(64) { ChessEngine.EMPTY }
        board[sq("g1")] = ChessEngine.KING * ChessEngine.WHITE
        board[sq("h2")] = ChessEngine.PAWN * ChessEngine.WHITE
        board[sq("g2")] = ChessEngine.PAWN * ChessEngine.WHITE
        board[sq("f2")] = ChessEngine.PAWN * ChessEngine.WHITE
        board[sq("e8")] = ChessEngine.KING * ChessEngine.BLACK
        board[sq("d5")] = ChessEngine.ROOK * ChessEngine.BLACK

        val state = ChessState(
            board = board,
            currentTurnColor = ChessEngine.BLACK,
            whiteCastleK = false,
            whiteCastleQ = false,
            blackCastleK = false,
            blackCastleQ = false
        )
        val botMove = ChessEngine.chooseBestMove(state, depth = 3)
        assertNotNull(botMove)
        val after = ChessEngine.applyMove(state, botMove!!.fromSq, botMove.toSq, botMove.promotionType)
        assertEquals(ChessGameResult.BLACK_WIN_CHECKMATE, after.result)
    }

    @Test
    fun `sequential local moves update board and nextRound resets nonces while keeping score`() {
        var s = ChessEngine.createInitialState(whiteScore = 1, blackScore = 0, draws = 0, roundNumber = 1)
        s = ChessEngine.applyMove(s, sq("e2"), sq("e4"))
        assertEquals(ChessEngine.BLACK, s.currentTurnColor)
        assertEquals(ChessEngine.PAWN * ChessEngine.WHITE, s.board[sq("e4")])
        assertEquals(ChessEngine.EMPTY, s.board[sq("e2")])
        assertEquals(1, s.lastMoveNonce)

        s = ChessEngine.applyMove(s, sq("e7"), sq("e5"))
        assertEquals(ChessEngine.WHITE, s.currentTurnColor)
        assertEquals(2, s.lastMoveNonce)

        val round2 = ChessEngine.nextRound(s)
        assertEquals(2, round2.roundNumber)
        assertEquals(1, round2.whiteScore)
        assertEquals(0, round2.lastMoveNonce)
        assertEquals(ChessEngine.WHITE, round2.currentTurnColor)
        assertEquals(ChessGameResult.ONGOING, round2.result)
    }
}
