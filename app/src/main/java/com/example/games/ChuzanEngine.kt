package com.example.games

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Pure domain engine & fixed-level strategic AI for the traditional Kurdish game «چوزان» (Chuzan).
 *
 * Topology:
 * - Strictly 24 occupiable points across 3 concentric squares (0..7 outer, 8..15 middle, 16..23 inner).
 * - 20 valid straight 3-point lines (12 square edges + 4 orthogonal midpoint spokes + 4 corner diagonals).
 * - Movement follows ONLY the edges along those 20 lines (unless a player has exactly 3 pieces remaining,
 *   which grants independent free movement / flying to any empty point).
 */
@Serializable
enum class ChuzanColor(val persianName: String) {
    RED("قرمز"),
    BLUE("آبی");

    fun other(): ChuzanColor = if (this == RED) BLUE else RED
}

@Serializable
enum class ChuzanMode(val titleFa: String) {
    LOCAL_TWO_PLAYER("بازی دونفره محلی"),
    VS_AI("بازی با هوش مصنوعی"),
    WIFI_DIRECT("بازی با Wi-Fi Direct")
}

@Serializable
enum class ChuzanPhase {
    PLACEMENT,
    MOVEMENT,
    CAPTURE,
    GAME_OVER
}

@Serializable
enum class ChuzanWinReason(val descriptionFa: String) {
    REDUCED_TO_TWO("تعداد مهره‌های حریف به ۲ عدد کاهش یافت"),
    NO_LEGAL_MOVES("حریف هیچ حرکت قانونی در صفحه ندارد")
}

@Serializable
enum class ChuzanMillType {
    CHUZ,
    DOBER_CHUZAN
}

@Serializable
data class ChuzanMillEvent(
    val id: Long,
    val type: ChuzanMillType,
    val scorer: ChuzanColor,
    val formedLines: List<List<Int>>
)

@Serializable
data class ChuzanMoveVisual(
    val id: Long,
    val color: ChuzanColor,
    val fromNode: Int?, // null during placement
    val toNode: Int
)

@Serializable
data class ChuzanPlayerStats(
    val color: ChuzanColor,
    val name: String,
    val inHand: Int = 12,
    val onBoard: Int = 0,
    val capturedCount: Int = 0,
    val lostCount: Int = 0,
    val movesCount: Int = 0,
    val chuzCount: Int = 0,
    val doberChuzanCount: Int = 0
) {
    val remainingPieces: Int
        get() = inHand + onBoard
}

@Serializable
data class ChuzanGameState(
    val mode: ChuzanMode,
    val board: List<ChuzanColor?> = List(24) { null },
    val phase: ChuzanPhase = ChuzanPhase.PLACEMENT,
    val currentTurn: ChuzanColor = ChuzanColor.RED,
    val startingPlayer: ChuzanColor = ChuzanColor.RED,
    val redStats: ChuzanPlayerStats = ChuzanPlayerStats(ChuzanColor.RED, "بازیکن اول"),
    val blueStats: ChuzanPlayerStats = ChuzanPlayerStats(ChuzanColor.BLUE, "بازیکن دوم"),
    val selectedNode: Int? = null,
    val pendingCaptures: Int = 0,
    val winner: ChuzanColor? = null,
    val winReason: ChuzanWinReason? = null,
    val turnToken: Long = 1L,
    val lastMillEvent: ChuzanMillEvent? = null,
    val lastMoveVisual: ChuzanMoveVisual? = null
) {
    fun statsOf(color: ChuzanColor): ChuzanPlayerStats =
        if (color == ChuzanColor.RED) redStats else blueStats

    fun isAiTurn(): Boolean =
        mode == ChuzanMode.VS_AI &&
            phase != ChuzanPhase.GAME_OVER &&
            currentTurn == ChuzanColor.BLUE

    fun isCurrentPlayerFlying(): Boolean {
        if (phase != ChuzanPhase.MOVEMENT) return false
        return statsOf(currentTurn).remainingPieces == 3
    }
}

data class ChuzanNodeCoord(
    val id: Int,
    val x: Float,
    val y: Float,
    val ring: Int, // 0=outer, 1=middle, 2=inner
    val isCorner: Boolean
)

object ChuzanBoardGraph {

    const val NODE_COUNT = 24

    /**
     * Exact symmetrical normalized [0f..1f] coordinates for all 24 points:
     * Outer ring (0..7):  margin 0.08..0.92
     * Middle ring (8..15): margin 0.22..0.78
     * Inner ring (16..23): margin 0.36..0.64
     * Order per ring clockwise from top-left:
     * 0:TL, 1:TM, 2:TR, 3:RM, 4:BR, 5:BM, 6:BL, 7:LM
     */
    val nodes: List<ChuzanNodeCoord> = buildList {
        val margins = floatArrayOf(0.08f, 0.22f, 0.36f)
        for (ring in 0..2) {
            val lo = margins[ring]
            val hi = 1f - lo
            val mid = 0.5f
            val base = ring * 8
            add(ChuzanNodeCoord(base + 0, lo, lo, ring, isCorner = true))
            add(ChuzanNodeCoord(base + 1, mid, lo, ring, isCorner = false))
            add(ChuzanNodeCoord(base + 2, hi, lo, ring, isCorner = true))
            add(ChuzanNodeCoord(base + 3, hi, mid, ring, isCorner = false))
            add(ChuzanNodeCoord(base + 4, hi, hi, ring, isCorner = true))
            add(ChuzanNodeCoord(base + 5, mid, hi, ring, isCorner = false))
            add(ChuzanNodeCoord(base + 6, lo, hi, ring, isCorner = true))
            add(ChuzanNodeCoord(base + 7, lo, mid, ring, isCorner = false))
        }
    }

    /**
     * All 20 valid straight 3-point lines («چوز»):
     * - 12 square edges (4 per ring)
     * - 4 radial midpoint orthogonal lines
     * - 4 radial diagonal corner-to-corner lines
     */
    val millLines: List<List<Int>> = listOf(
        // Outer square
        listOf(0, 1, 2),
        listOf(2, 3, 4),
        listOf(4, 5, 6),
        listOf(6, 7, 0),
        // Middle square
        listOf(8, 9, 10),
        listOf(10, 11, 12),
        listOf(12, 13, 14),
        listOf(14, 15, 8),
        // Inner square
        listOf(16, 17, 18),
        listOf(18, 19, 20),
        listOf(20, 21, 22),
        listOf(22, 23, 16),
        // Orthogonal midpoint spokes
        listOf(1, 9, 17),
        listOf(3, 11, 19),
        listOf(5, 13, 21),
        listOf(7, 15, 23),
        // Diagonal corner-to-corner lines
        listOf(0, 8, 16),
        listOf(2, 10, 18),
        listOf(4, 12, 20),
        listOf(6, 14, 22)
    )

    val millsByNode: List<List<List<Int>>> = List(NODE_COUNT) { node ->
        millLines.filter { node in it }
    }

    val edges: List<Pair<Int, Int>> = buildList {
        val seen = HashSet<Pair<Int, Int>>()
        for (line in millLines) {
            val e1 = min(line[0], line[1]) to max(line[0], line[1])
            val e2 = min(line[1], line[2]) to max(line[1], line[2])
            if (seen.add(e1)) add(e1)
            if (seen.add(e2)) add(e2)
        }
    }

    val adjacency: List<List<Int>> = List(NODE_COUNT) { node ->
        val neighbors = linkedSetOf<Int>()
        for ((a, b) in edges) {
            if (a == node) neighbors.add(b)
            else if (b == node) neighbors.add(a)
        }
        neighbors.toList()
    }
}

object ChuzanEngine {

    const val TURN_DURATION_SECONDS = 60
    const val DEFAULT_PLAYER_ONE_NAME = "بازیکن اول"
    const val FIXED_SECOND_PLAYER_NAME = "بازیکن دوم"
    const val FIXED_AI_NAME = "هوش مصنوعی"

    fun newMatch(
        mode: ChuzanMode,
        playerOneName: String,
        playerTwoName: String? = null,
        random: Random = Random.Default,
        forcedStarter: ChuzanColor? = null
    ): ChuzanGameState {
        val p1Name = playerOneName.trim().ifBlank { DEFAULT_PLAYER_ONE_NAME }
        val p2Name = when (mode) {
            ChuzanMode.LOCAL_TWO_PLAYER -> playerTwoName?.trim()?.ifBlank { FIXED_SECOND_PLAYER_NAME }
                ?: FIXED_SECOND_PLAYER_NAME
            ChuzanMode.VS_AI -> FIXED_AI_NAME
            ChuzanMode.WIFI_DIRECT -> playerTwoName?.trim()?.ifBlank { FIXED_SECOND_PLAYER_NAME }
                ?: FIXED_SECOND_PLAYER_NAME
        }
        val starter = forcedStarter ?: if (random.nextBoolean()) ChuzanColor.RED else ChuzanColor.BLUE
        return ChuzanGameState(
            mode = mode,
            board = List(ChuzanBoardGraph.NODE_COUNT) { null },
            phase = ChuzanPhase.PLACEMENT,
            currentTurn = starter,
            startingPlayer = starter,
            redStats = ChuzanPlayerStats(color = ChuzanColor.RED, name = p1Name),
            blueStats = ChuzanPlayerStats(color = ChuzanColor.BLUE, name = p2Name),
            selectedNode = null,
            pendingCaptures = 0,
            winner = null,
            winReason = null,
            turnToken = 1L,
            lastMillEvent = null,
            lastMoveVisual = null
        )
    }

    fun applyTap(state: ChuzanGameState, nodeId: Int): ChuzanGameState {
        if (nodeId !in 0 until ChuzanBoardGraph.NODE_COUNT) return state
        return when (state.phase) {
            ChuzanPhase.PLACEMENT -> {
                if (state.board[nodeId] == null) placePiece(state, nodeId) else state
            }
            ChuzanPhase.MOVEMENT -> {
                val occupant = state.board[nodeId]
                val currentSelected = state.selectedNode
                when {
                    occupant == state.currentTurn -> selectPiece(state, nodeId)
                    occupant == null && currentSelected != null -> movePiece(state, currentSelected, nodeId)
                    else -> state
                }
            }
            ChuzanPhase.CAPTURE -> {
                if (state.board[nodeId] == state.currentTurn.other()) capturePiece(state, nodeId) else state
            }
            ChuzanPhase.GAME_OVER -> state
        }
    }

    fun legalTargetsForNode(state: ChuzanGameState, fromNode: Int): List<Int> {
        if (state.phase != ChuzanPhase.MOVEMENT) return emptyList()
        if (fromNode !in 0 until ChuzanBoardGraph.NODE_COUNT) return emptyList()
        if (state.board[fromNode] != state.currentTurn) return emptyList()
        val isFlying = state.statsOf(state.currentTurn).remainingPieces == 3
        return if (isFlying) {
            (0 until ChuzanBoardGraph.NODE_COUNT).filter { state.board[it] == null }
        } else {
            ChuzanBoardGraph.adjacency[fromNode].filter { state.board[it] == null }
        }
    }

    fun hasAnyLegalMove(board: List<ChuzanColor?>, color: ChuzanColor, remainingPieces: Int): Boolean {
        if (remainingPieces <= 2) return false
        if (remainingPieces == 3) {
            val hasPiece = board.any { it == color }
            val hasEmpty = board.any { it == null }
            return hasPiece && hasEmpty
        }
        for (i in 0 until ChuzanBoardGraph.NODE_COUNT) {
            if (board[i] == color) {
                for (n in ChuzanBoardGraph.adjacency[i]) {
                    if (board[n] == null) return true
                }
            }
        }
        return false
    }

    fun newlyFormedMillsAt(
        boardAfterPlacementOrMove: List<ChuzanColor?>,
        placedOrMovedToNode: Int,
        color: ChuzanColor
    ): List<List<Int>> {
        return ChuzanBoardGraph.millsByNode[placedOrMovedToNode].filter { line ->
            line.all { boardAfterPlacementOrMove[it] == color }
        }
    }

    fun placePiece(state: ChuzanGameState, node: Int): ChuzanGameState {
        if (state.phase != ChuzanPhase.PLACEMENT) return state
        if (node !in 0 until ChuzanBoardGraph.NODE_COUNT) return state
        if (state.board[node] != null) return state

        val mover = state.currentTurn
        val moverStats = state.statsOf(mover)
        if (moverStats.inHand <= 0) return state

        val newBoard = state.board.toMutableList()
        newBoard[node] = mover

        val updatedMover = moverStats.copy(
            inHand = moverStats.inHand - 1,
            onBoard = moverStats.onBoard + 1,
            movesCount = moverStats.movesCount + 1
        )
        val formed = newlyFormedMillsAt(newBoard, node, mover)
        val newVisual = ChuzanMoveVisual(
            id = state.turnToken + 1000L,
            color = mover,
            fromNode = null,
            toNode = node
        )

        var nextState = withUpdatedStats(state, updatedMover).copy(
            board = newBoard,
            selectedNode = null,
            lastMoveVisual = newVisual
        )

        return resolveAfterAction(nextState, mover, formed)
    }

    fun selectPiece(state: ChuzanGameState, node: Int): ChuzanGameState {
        if (state.phase != ChuzanPhase.MOVEMENT) return state
        if (node !in 0 until ChuzanBoardGraph.NODE_COUNT) return state
        if (state.board[node] != state.currentTurn) return state
        val nextSelected = if (state.selectedNode == node) null else node
        return state.copy(selectedNode = nextSelected)
    }

    fun movePiece(state: ChuzanGameState, fromNode: Int, toNode: Int): ChuzanGameState {
        if (state.phase != ChuzanPhase.MOVEMENT) return state
        if (fromNode !in 0 until ChuzanBoardGraph.NODE_COUNT || toNode !in 0 until ChuzanBoardGraph.NODE_COUNT) {
            return state
        }
        val mover = state.currentTurn
        if (state.board[fromNode] != mover || state.board[toNode] != null) return state
        val isFlying = state.statsOf(mover).remainingPieces == 3
        if (!isFlying && toNode !in ChuzanBoardGraph.adjacency[fromNode]) return state

        val newBoard = state.board.toMutableList()
        newBoard[fromNode] = null
        newBoard[toNode] = mover

        val moverStats = state.statsOf(mover).let {
            it.copy(movesCount = it.movesCount + 1)
        }
        val formed = newlyFormedMillsAt(newBoard, toNode, mover)
        val newVisual = ChuzanMoveVisual(
            id = state.turnToken + 1000L,
            color = mover,
            fromNode = fromNode,
            toNode = toNode
        )

        val nextState = withUpdatedStats(state, moverStats).copy(
            board = newBoard,
            selectedNode = null,
            lastMoveVisual = newVisual
        )
        return resolveAfterAction(nextState, mover, formed)
    }

    fun capturePiece(state: ChuzanGameState, targetNode: Int): ChuzanGameState {
        if (state.phase != ChuzanPhase.CAPTURE || state.pendingCaptures <= 0) return state
        if (targetNode !in 0 until ChuzanBoardGraph.NODE_COUNT) return state

        val capturer = state.currentTurn
        val victim = capturer.other()
        // Any opponent piece on the board (including pieces inside opponent's mills) can be captured.
        if (state.board[targetNode] != victim) return state

        val newBoard = state.board.toMutableList()
        newBoard[targetNode] = null

        val capturerStats = state.statsOf(capturer).let {
            it.copy(capturedCount = it.capturedCount + 1)
        }
        val victimStats = state.statsOf(victim).let {
            it.copy(
                onBoard = (it.onBoard - 1).coerceAtLeast(0),
                lostCount = it.lostCount + 1
            )
        }

        val remainingPending = state.pendingCaptures - 1
        var next = state.copy(
            board = newBoard,
            redStats = if (capturer == ChuzanColor.RED) capturerStats else victimStats,
            blueStats = if (capturer == ChuzanColor.BLUE) capturerStats else victimStats,
            pendingCaptures = remainingPending
        )

        // Immediate victory if victim is reduced to 2 remaining pieces (onBoard + inHand).
        if (victimStats.remainingPieces <= 2) {
            return next.copy(
                phase = ChuzanPhase.GAME_OVER,
                pendingCaptures = 0,
                winner = capturer,
                winReason = ChuzanWinReason.REDUCED_TO_TWO,
                turnToken = state.turnToken + 1L
            )
        }

        // More captures remain from a «دوبرچوزان» (or 3-mill) move — keep capturing step-by-step.
        if (remainingPending > 0 && newBoard.any { it == victim }) {
            return next
        }

        return handoffTurn(next.copy(pendingCaptures = 0), justFinishedPlayer = capturer)
    }

    private fun resolveAfterAction(
        state: ChuzanGameState,
        mover: ChuzanColor,
        formedLines: List<List<Int>>
    ): ChuzanGameState {
        if (formedLines.isNotEmpty()) {
            val millCount = formedLines.size
            val isDober = millCount >= 2
            val prev = state.statsOf(mover)
            val updatedMover = prev.copy(
                chuzCount = prev.chuzCount + millCount,
                doberChuzanCount = prev.doberChuzanCount + if (isDober) 1 else 0
            )
            val event = ChuzanMillEvent(
                id = state.turnToken * 31L + formedLines.hashCode(),
                type = if (isDober) ChuzanMillType.DOBER_CHUZAN else ChuzanMillType.CHUZ,
                scorer = mover,
                formedLines = formedLines
            )
            val opponentOnBoard = state.board.count { it == mover.other() }
            if (opponentOnBoard > 0) {
                return withUpdatedStats(state, updatedMover).copy(
                    phase = ChuzanPhase.CAPTURE,
                    pendingCaptures = millCount,
                    lastMillEvent = event
                )
            }
            return handoffTurn(
                withUpdatedStats(state, updatedMover).copy(lastMillEvent = event),
                justFinishedPlayer = mover
            )
        }
        return handoffTurn(state, justFinishedPlayer = mover)
    }

    private fun handoffTurn(state: ChuzanGameState, justFinishedPlayer: ChuzanColor): ChuzanGameState {
        val nextPlayer = justFinishedPlayer.other()
        val nextPhase = if (state.redStats.inHand == 0 && state.blueStats.inHand == 0) {
            ChuzanPhase.MOVEMENT
        } else {
            ChuzanPhase.PLACEMENT
        }

        val nextStats = state.statsOf(nextPlayer)
        if (nextStats.remainingPieces <= 2) {
            return state.copy(
                phase = ChuzanPhase.GAME_OVER,
                winner = justFinishedPlayer,
                winReason = ChuzanWinReason.REDUCED_TO_TWO,
                turnToken = state.turnToken + 1L
            )
        }

        if (nextPhase == ChuzanPhase.MOVEMENT &&
            !hasAnyLegalMove(state.board, nextPlayer, nextStats.remainingPieces)
        ) {
            return state.copy(
                phase = ChuzanPhase.GAME_OVER,
                winner = justFinishedPlayer,
                winReason = ChuzanWinReason.NO_LEGAL_MOVES,
                turnToken = state.turnToken + 1L
            )
        }

        return state.copy(
            phase = nextPhase,
            currentTurn = nextPlayer,
            selectedNode = null,
            pendingCaptures = 0,
            turnToken = state.turnToken + 1L
        )
    }

    private fun withUpdatedStats(state: ChuzanGameState, updated: ChuzanPlayerStats): ChuzanGameState {
        return if (updated.color == ChuzanColor.RED) {
            state.copy(redStats = updated)
        } else {
            state.copy(blueStats = updated)
        }
    }
}

/**
 * Single fixed-level strategic AI for «چوزان».
 * Follows all human rules identically:
 * - Places 1 piece per turn in placement phase, moves to adjacent point unless remainingPieces == 3 (flying),
 *   and executes captures step-by-step.
 * - Looks ahead using alpha-beta minimax + double-mill («دوبرچوزان»), threat-blocking, hub-control,
 *   mobility-squeezing, and smart capture selection.
 */
object ChuzanAi {

    private data class SimBoard(
        val cells: Array<ChuzanColor?>,
        var redInHand: Int,
        var blueInHand: Int,
        var redOnBoard: Int,
        var blueOnBoard: Int
    ) {
        fun clone(): SimBoard = SimBoard(cells.copyOf(), redInHand, blueInHand, redOnBoard, blueOnBoard)
        fun remaining(c: ChuzanColor): Int = if (c == ChuzanColor.RED) redInHand + redOnBoard else blueInHand + blueOnBoard
        fun inHand(c: ChuzanColor): Int = if (c == ChuzanColor.RED) redInHand else blueInHand
    }

    fun choosePlacement(state: ChuzanGameState, random: Random = Random.Default): Int? {
        if (state.phase != ChuzanPhase.PLACEMENT) return null
        val ai = state.currentTurn
        val opp = ai.other()
        val empties = (0 until ChuzanBoardGraph.NODE_COUNT).filter { state.board[it] == null }
        if (empties.isEmpty()) return null
        if (empties.size == 1) return empties.first()

        val sim = toSim(state)
        // Candidate scoring for move ordering
        val ordered = empties.sortedByDescending { node ->
            quickPlacementScore(sim, node, ai, opp)
        }.take(10)

        var bestScore = Int.MIN_VALUE
        val bestNodes = mutableListOf<Int>()

        for (node in ordered) {
            val next = sim.clone()
            next.cells[node] = ai
            if (ai == ChuzanColor.RED) {
                next.redInHand--; next.redOnBoard++
            } else {
                next.blueInHand--; next.blueOnBoard++
            }
            val mills = countNewMills(next.cells, node, ai)
            var branchScore = mills * 950 + if (mills >= 2) 1400 else 0
            if (mills > 0) {
                repeat(mills) {
                    val cap = pickBestCaptureNode(next.cells, opp, ai)
                    if (cap != null) {
                        next.cells[cap] = null
                        if (opp == ChuzanColor.RED) next.redOnBoard-- else next.blueOnBoard--
                    }
                }
            }
            if (next.remaining(opp) <= 2) return node

            // 1-ply opponent counter-response + positional evaluation
            branchScore += if (next.redInHand > 0 || next.blueInHand > 0) {
                evaluatePlacementResponse(next, ai, opp)
            } else {
                evaluateMovementBoard(next, ai, opp, turn = opp)
            }

            if (branchScore > bestScore) {
                bestScore = branchScore
                bestNodes.clear()
                bestNodes.add(node)
            } else if (branchScore == bestScore) {
                bestNodes.add(node)
            }
        }
        return bestNodes[random.nextInt(bestNodes.size)]
    }

    fun chooseMove(state: ChuzanGameState, random: Random = Random.Default): Pair<Int, Int>? {
        if (state.phase != ChuzanPhase.MOVEMENT) return null
        val ai = state.currentTurn
        val opp = ai.other()
        val sim = toSim(state)
        val moves = generateLegalMoves(sim, ai)
        if (moves.isEmpty()) return null

        val ordered = moves.sortedByDescending { (from, to) ->
            quickMovePriority(sim, from, to, ai, opp)
        }

        val searchLimit = if (ordered.size > 20) 20 else ordered.size
        var bestScore = Int.MIN_VALUE
        val bestMoves = mutableListOf<Pair<Int, Int>>()

        for (idx in 0 until searchLimit) {
            val move = ordered[idx]
            val (from, to) = move
            val next = sim.clone()
            val wasInMill = countNewMills(next.cells, from, ai) > 0
            next.cells[from] = null
            next.cells[to] = ai
            val formed = countNewMills(next.cells, to, ai)
            var immediateBonus = 0
            if (formed > 0) {
                immediateBonus += formed * 620 + if (formed >= 2) 1200 else 0
                repeat(formed) {
                    val cap = pickBestCaptureNode(next.cells, opp, ai)
                    if (cap != null) {
                        next.cells[cap] = null
                        if (opp == ChuzanColor.RED) next.redOnBoard-- else next.blueOnBoard--
                    }
                }
            } else if (wasInMill) {
                // Discourage breaking an existing mill for nothing unless tactical value outweighs it
                immediateBonus -= 95
            }

            if (next.remaining(opp) <= 2 ||
                !ChuzanEngine.hasAnyLegalMove(next.cells.toList(), opp, next.remaining(opp))
            ) {
                return move
            }

            val searchScore = immediateBonus + alphabetaMovement(
                sim = next,
                depth = 2,
                alpha = Int.MIN_VALUE / 2,
                beta = Int.MAX_VALUE / 2,
                maximizingFor = ai,
                currentPlayer = opp
            )

            if (searchScore > bestScore) {
                bestScore = searchScore
                bestMoves.clear()
                bestMoves.add(move)
            } else if (searchScore == bestScore) {
                bestMoves.add(move)
            }
        }
        return bestMoves[random.nextInt(bestMoves.size)]
    }

    fun chooseCapture(state: ChuzanGameState, random: Random = Random.Default): Int? {
        if (state.phase != ChuzanPhase.CAPTURE) return null
        val ai = state.currentTurn
        val opp = ai.other()
        val cells = state.board.toTypedArray()
        return pickBestCaptureNode(cells, victim = opp, capturer = ai)
            ?: (0 until ChuzanBoardGraph.NODE_COUNT).filter { cells[it] == opp }.let { list ->
                if (list.isEmpty()) null else list[random.nextInt(list.size)]
            }
    }

    private fun alphabetaMovement(
        sim: SimBoard,
        depth: Int,
        alpha: Int,
        beta: Int,
        maximizingFor: ChuzanColor,
        currentPlayer: ChuzanColor
    ): Int {
        val opp = currentPlayer.other()
        val ai = maximizingFor
        val human = ai.other()

        if (sim.remaining(ai) <= 2) return -90_000 - depth * 100
        if (sim.remaining(human) <= 2) return 90_000 + depth * 100
        if (!ChuzanEngine.hasAnyLegalMove(sim.cells.toList(), currentPlayer, sim.remaining(currentPlayer))) {
            return if (currentPlayer == ai) -90_000 - depth * 100 else 90_000 + depth * 100
        }
        if (depth <= 0) {
            return evaluateMovementBoard(sim, ai, human, turn = currentPlayer)
        }

        val moves = generateLegalMoves(sim, currentPlayer)
            .sortedByDescending { (f, t) -> quickMovePriority(sim, f, t, currentPlayer, opp) }
            .take(12)

        var a = alpha
        var b = beta

        if (currentPlayer == ai) {
            var value = Int.MIN_VALUE / 2
            for ((from, to) in moves) {
                val next = sim.clone()
                next.cells[from] = null
                next.cells[to] = currentPlayer
                val formed = countNewMills(next.cells, to, currentPlayer)
                repeat(formed) {
                    val cap = pickBestCaptureNode(next.cells, opp, currentPlayer)
                    if (cap != null) {
                        next.cells[cap] = null
                        if (opp == ChuzanColor.RED) next.redOnBoard-- else next.blueOnBoard--
                    }
                }
                val child = alphabetaMovement(next, depth - 1, a, b, ai, opp) +
                    if (formed >= 2) 550 else if (formed == 1) 240 else 0
                value = max(value, child)
                a = max(a, value)
                if (a >= b) break
            }
            return value
        } else {
            var value = Int.MAX_VALUE / 2
            for ((from, to) in moves) {
                val next = sim.clone()
                next.cells[from] = null
                next.cells[to] = currentPlayer
                val formed = countNewMills(next.cells, to, currentPlayer)
                repeat(formed) {
                    val cap = pickBestCaptureNode(next.cells, opp, currentPlayer)
                    if (cap != null) {
                        next.cells[cap] = null
                        if (opp == ChuzanColor.RED) next.redOnBoard-- else next.blueOnBoard--
                    }
                }
                val child = alphabetaMovement(next, depth - 1, a, b, ai, opp) -
                    if (formed >= 2) 600 else if (formed == 1) 260 else 0
                value = min(value, child)
                b = min(b, value)
                if (a >= b) break
            }
            return value
        }
    }

    private fun evaluatePlacementResponse(sim: SimBoard, ai: ChuzanColor, opp: ChuzanColor): Int {
        val oppEmpties = (0 until ChuzanBoardGraph.NODE_COUNT).filter { sim.cells[it] == null }
        if (oppEmpties.isEmpty()) return evaluatePlacementPosition(sim, ai, opp)

        val topOpp = oppEmpties.sortedByDescending { quickPlacementScore(sim, it, opp, ai) }.take(5)
        var worstForAi = Int.MAX_VALUE
        for (oppNode in topOpp) {
            val next = sim.clone()
            next.cells[oppNode] = opp
            if (opp == ChuzanColor.RED) {
                next.redInHand--; next.redOnBoard++
            } else {
                next.blueInHand--; next.blueOnBoard++
            }
            val oppMills = countNewMills(next.cells, oppNode, opp)
            var penalty = oppMills * 820 + if (oppMills >= 2) 1300 else 0
            repeat(oppMills) {
                val cap = pickBestCaptureNode(next.cells, ai, opp)
                if (cap != null) {
                    next.cells[cap] = null
                    if (ai == ChuzanColor.RED) next.redOnBoard-- else next.blueOnBoard--
                }
            }
            val score = evaluatePlacementPosition(next, ai, opp) - penalty
            if (score < worstForAi) worstForAi = score
        }
        return worstForAi
    }

    private fun quickPlacementScore(sim: SimBoard, node: Int, player: ChuzanColor, opp: ChuzanColor): Int {
        var score = 0
        // Immediate mills & double-mill detection
        var playerFormed = 0
        var playerTwoInRow = 0
        var oppThreatsBlocked = 0

        for (line in ChuzanBoardGraph.millsByNode[node]) {
            var myCount = 0
            var oppCount = 0
            for (p in line) {
                if (p == node) continue
                when (sim.cells[p]) {
                    player -> myCount++
                    opp -> oppCount++
                    else -> Unit
                }
            }
            if (myCount == 2 && oppCount == 0) playerFormed++
            if (myCount == 1 && oppCount == 0) playerTwoInRow++
            if (oppCount == 2 && myCount == 0) oppThreatsBlocked++
        }

        score += playerFormed * 2400
        if (playerFormed >= 2) score += 2600 // Dober-Chuzan!
        score += oppThreatsBlocked * 1350
        if (oppThreatsBlocked >= 2) score += 900
        score += playerTwoInRow * 145
        if (playerTwoInRow >= 2) score += 260 // Fork setup for double mill

        // Prefer degree-4 hubs (middle ring) and 3-line intersections
        score += ChuzanBoardGraph.adjacency[node].size * 28
        if (ChuzanBoardGraph.nodes[node].ring == 1) score += 22
        return score
    }

    private fun quickMovePriority(
        sim: SimBoard,
        from: Int,
        to: Int,
        mover: ChuzanColor,
        opp: ChuzanColor
    ): Int {
        var score = 0
        val wasInMill = countNewMills(sim.cells, from, mover) > 0
        sim.cells[from] = null
        sim.cells[to] = mover
        val formed = countNewMills(sim.cells, to, mover)
        sim.cells[to] = null
        sim.cells[from] = mover

        score += formed * 1600 + if (formed >= 2) 2000 else 0

        // Check if `to` blocks an opponent open mill
        var blocks = 0
        for (line in ChuzanBoardGraph.millsByNode[to]) {
            var oppCount = 0
            var myCount = 0
            for (p in line) {
                if (p == to || p == from) continue
                when (sim.cells[p]) {
                    opp -> oppCount++
                    mover -> myCount++
                    else -> Unit
                }
            }
            if (oppCount == 2 && myCount == 0) blocks++
        }
        score += blocks * 450
        if (wasInMill && formed == 0) score -= 120
        score += ChuzanBoardGraph.adjacency[to].size * 15
        return score
    }

    private fun evaluatePlacementPosition(sim: SimBoard, ai: ChuzanColor, opp: ChuzanColor): Int {
        var score = (sim.remaining(ai) - sim.remaining(opp)) * 340
        var aiTwo = 0
        var oppTwo = 0
        var aiMills = 0
        var oppMills = 0
        for (line in ChuzanBoardGraph.millLines) {
            var a = 0
            var o = 0
            for (p in line) {
                when (sim.cells[p]) {
                    ai -> a++
                    opp -> o++
                    else -> Unit
                }
            }
            if (a == 3) aiMills++
            else if (o == 3) oppMills++
            else if (a == 2 && o == 0) aiTwo++
            else if (o == 2 && a == 0) oppTwo++
        }
        score += (aiMills - oppMills) * 85
        score += aiTwo * 70 - oppTwo * 78

        // Control intersections and open neighbors
        for (i in 0 until ChuzanBoardGraph.NODE_COUNT) {
            val deg = ChuzanBoardGraph.adjacency[i].size
            when (sim.cells[i]) {
                ai -> score += deg * 10
                opp -> score -= deg * 10
                else -> Unit
            }
        }
        return score
    }

    private fun evaluateMovementBoard(
        sim: SimBoard,
        ai: ChuzanColor,
        opp: ChuzanColor,
        turn: ChuzanColor
    ): Int {
        var score = (sim.remaining(ai) - sim.remaining(opp)) * 420

        var aiMills = 0
        var oppMills = 0
        var aiOpenThreats = 0
        var oppOpenThreats = 0
        var aiReadySwitch = 0
        var oppReadySwitch = 0

        for (line in ChuzanBoardGraph.millLines) {
            var a = 0
            var o = 0
            var emptyNode = -1
            for (p in line) {
                when (sim.cells[p]) {
                    ai -> a++
                    opp -> o++
                    else -> emptyNode = p
                }
            }
            when {
                a == 3 -> aiMills++
                o == 3 -> oppMills++
                a == 2 && o == 0 -> {
                    aiOpenThreats++
                    if (emptyNode >= 0 && ChuzanBoardGraph.adjacency[emptyNode].any {
                            it !in line && sim.cells[it] == ai
                        }
                    ) {
                        aiReadySwitch++
                    }
                }
                o == 2 && a == 0 -> {
                    oppOpenThreats++
                    if (emptyNode >= 0 && ChuzanBoardGraph.adjacency[emptyNode].any {
                            it !in line && sim.cells[it] == opp
                        }
                    ) {
                        oppReadySwitch++
                    }
                }
            }
        }

        val aiMovesCount = countLegalMoves(sim, ai)
        val oppMovesCount = countLegalMoves(sim, opp)

        score += (aiMills - oppMills) * 90
        score += aiOpenThreats * 52 - oppOpenThreats * 58
        score += aiReadySwitch * 120 - oppReadySwitch * 145
        if (aiReadySwitch >= 2) score += 160
        if (oppReadySwitch >= 2) score -= 180
        score += (aiMovesCount - oppMovesCount) * 18
        if (oppMovesCount in 1..2 && sim.remaining(opp) > 3) score += 140
        if (aiMovesCount in 1..2 && sim.remaining(ai) > 3) score -= 160
        if (turn == ai && aiReadySwitch > 0) score += 65
        if (turn == opp && oppReadySwitch > 0) score -= 75
        return score
    }

    private fun pickBestCaptureNode(
        cells: Array<ChuzanColor?>,
        victim: ChuzanColor,
        capturer: ChuzanColor
    ): Int? {
        val candidates = (0 until ChuzanBoardGraph.NODE_COUNT).filter { cells[it] == victim }
        if (candidates.isEmpty()) return null

        var bestNode = candidates.first()
        var bestScore = Int.MIN_VALUE
        for (node in candidates) {
            var score = 0
            // 1. Breaking victim's open 2-in-a-row threats (especially forks)
            var threatsBroken = 0
            var activeMillsBroken = 0
            for (line in ChuzanBoardGraph.millsByNode[node]) {
                var vCount = 0
                var cCount = 0
                for (p in line) {
                    if (p == node) continue
                    when (cells[p]) {
                        victim -> vCount++
                        capturer -> cCount++
                        else -> Unit
                    }
                }
                if (vCount == 1 && cCount == 0) threatsBroken++
                if (vCount == 2 && cCount == 0) activeMillsBroken++
            }
            score += threatsBroken * 180 + activeMillsBroken * 240
            if (threatsBroken >= 2) score += 150
            // 2. Does removing this piece open an immediate mill line for capturer?
            for (line in ChuzanBoardGraph.millsByNode[node]) {
                val cCount = line.count { cells[it] == capturer }
                val vOther = line.count { it != node && cells[it] == victim }
                if (cCount == 2 && vOther == 0) score += 260
            }
            // 3. Connectivity / hub value
            score += ChuzanBoardGraph.adjacency[node].size * 20
            val freeAdj = ChuzanBoardGraph.adjacency[node].count { cells[it] == null }
            score += freeAdj * 14

            if (score > bestScore) {
                bestScore = score
                bestNode = node
            }
        }
        return bestNode
    }

    private fun generateLegalMoves(sim: SimBoard, color: ChuzanColor): List<Pair<Int, Int>> {
        val isFlying = sim.remaining(color) == 3
        val result = ArrayList<Pair<Int, Int>>(32)
        if (isFlying) {
            val empties = (0 until ChuzanBoardGraph.NODE_COUNT).filter { sim.cells[it] == null }
            for (i in 0 until ChuzanBoardGraph.NODE_COUNT) {
                if (sim.cells[i] == color) {
                    for (e in empties) result.add(i to e)
                }
            }
        } else {
            for (i in 0 until ChuzanBoardGraph.NODE_COUNT) {
                if (sim.cells[i] == color) {
                    for (n in ChuzanBoardGraph.adjacency[i]) {
                        if (sim.cells[n] == null) result.add(i to n)
                    }
                }
            }
        }
        return result
    }

    private fun countLegalMoves(sim: SimBoard, color: ChuzanColor): Int {
        if (sim.remaining(color) == 3) {
            val empties = sim.cells.count { it == null }
            return sim.cells.count { it == color } * empties
        }
        var count = 0
        for (i in 0 until ChuzanBoardGraph.NODE_COUNT) {
            if (sim.cells[i] == color) {
                for (n in ChuzanBoardGraph.adjacency[i]) {
                    if (sim.cells[n] == null) count++
                }
            }
        }
        return count
    }

    private fun countNewMills(cells: Array<ChuzanColor?>, node: Int, color: ChuzanColor): Int {
        var count = 0
        for (line in ChuzanBoardGraph.millsByNode[node]) {
            if (line.all { cells[it] == color }) count++
        }
        return count
    }

    private fun toSim(state: ChuzanGameState): SimBoard = SimBoard(
        cells = state.board.toTypedArray(),
        redInHand = state.redStats.inHand,
        blueInHand = state.blueStats.inHand,
        redOnBoard = state.redStats.onBoard,
        blueOnBoard = state.blueStats.onBoard
    )
}

@Serializable
data class ChuzanActionPayload(
    val type: String, // "TAP_NODE" or "REPLAY"
    val nodeId: Int = -1
)

object ChuzanCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeState(state: ChuzanGameState): String =
        json.encodeToString(ChuzanGameState.serializer(), state)

    fun decodeState(raw: String): ChuzanGameState? {
        if (raw.isBlank() || raw == "{}") return null
        return runCatching {
            json.decodeFromString(ChuzanGameState.serializer(), raw)
        }.getOrNull()
    }

    fun encodeAction(payload: ChuzanActionPayload): String =
        json.encodeToString(ChuzanActionPayload.serializer(), payload)

    fun decodeAction(raw: String): ChuzanActionPayload? {
        if (raw.isBlank()) return null
        return runCatching {
            json.decodeFromString(ChuzanActionPayload.serializer(), raw)
        }.getOrNull()
    }
}

