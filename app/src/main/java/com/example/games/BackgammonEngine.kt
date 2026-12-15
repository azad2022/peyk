package com.example.games

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

@Serializable
enum class BackgammonPhase {
    AWAITING_ROLL,
    MOVING,
    CONFIRMING_TURN,
    GAME_OVER
}

@Serializable
data class BackgammonMoveStep(
    val fromPoint: Int, // 0 = Bar, 1..24 = Board points
    val toPoint: Int,   // 1..24 = Board points, 25 = Bear off tray
    val die: Int,
    val isHit: Boolean = false
)

@Serializable
data class BackgammonTurnSnapshot(
    val points: List<Int>,
    val whiteBar: Int,
    val blackBar: Int,
    val whiteBorneOff: Int,
    val blackBorneOff: Int,
    val remainingDice: List<Int>,
    val lastMoveFrom: Int,
    val lastMoveTo: Int,
    val lastMoveWasHit: Boolean
)

@Serializable
data class BackgammonState(
    val points: List<Int> = List(24) { 0 },
    val whiteBar: Int = 0,
    val blackBar: Int = 0,
    val whiteBorneOff: Int = 0,
    val blackBorneOff: Int = 0,
    val currentTurnColor: Int = BackgammonEngine.WHITE,
    val phase: BackgammonPhase = BackgammonPhase.AWAITING_ROLL,
    val isOpeningRoll: Boolean = true,
    val dice: List<Int> = emptyList(),
    val remainingDice: List<Int> = emptyList(),
    val turnHistory: List<BackgammonTurnSnapshot> = emptyList(),
    val turnRollNonce: Int = 0,
    val lastMoveFrom: Int = -1,
    val lastMoveTo: Int = -1,
    val lastMoveWasHit: Boolean = false,
    val lastMoveNonce: Int = 0,
    val winnerColor: Int = 0,
    val winMultiplier: Int = 0,
    val whiteScore: Int = 0,
    val blackScore: Int = 0,
    val roundNumber: Int = 1,
    val statusText: String = "برای شروع بازی، تاس آغازین را بریزید",
    val autoPassedMessage: String? = null
)

@Serializable
data class BackgammonActionPayload(
    val type: String, // ROLL, STEP, SEQUENCE, UNDO, CONFIRM_TURN, NEXT_ROUND, RESET_MATCH
    val fromPoint: Int = -1,
    val toPoint: Int = -1,
    val die: Int = 0,
    val steps: List<BackgammonMoveStep> = emptyList()
)

/**
 * Official Backgammon (تخته نرد استاندارد) rules engine, legal-move validator,
 * smart AI turn planner, and deterministic P2P payload codec.
 *
 * Coordinate convention:
 * - Points are numbered 1..24.
 * - WHITE (+1) moves 24 -> 1 (Home: 1..6, Bar entry: 19..24, Bear-off past 0 -> POINT_BEAR_OFF).
 * - BLACK (-1) moves 1 -> 24 (Home: 19..24, Bar entry: 1..6, Bear-off past 25 -> POINT_BEAR_OFF).
 */
object BackgammonEngine {

    const val WHITE = 1
    const val BLACK = -1
    const val POINT_BAR = 0
    const val POINT_BEAR_OFF = 25

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeState(state: BackgammonState): String = json.encodeToString(state)

    fun decodeState(raw: String): BackgammonState? = runCatching {
        json.decodeFromString<BackgammonState>(raw)
    }.getOrNull()

    fun encodeAction(action: BackgammonActionPayload): String = json.encodeToString(action)

    fun decodeAction(raw: String): BackgammonActionPayload? = runCatching {
        json.decodeFromString<BackgammonActionPayload>(raw)
    }.getOrNull()

    fun standardInitialPoints(): List<Int> {
        val arr = IntArray(24)
        // White (+1) moves 24 -> 1
        arr[23] = 2   // Point 24
        arr[12] = 5   // Point 13
        arr[7] = 3    // Point 8
        arr[5] = 5    // Point 6
        // Black (-1) moves 1 -> 24
        arr[0] = -2   // Point 1
        arr[11] = -5  // Point 12
        arr[16] = -3  // Point 17
        arr[18] = -5  // Point 19
        return arr.toList()
    }

    fun createInitialState(
        whiteScore: Int = 0,
        blackScore: Int = 0,
        roundNumber: Int = 1
    ): BackgammonState = BackgammonState(
        points = standardInitialPoints(),
        whiteScore = whiteScore,
        blackScore = blackScore,
        roundNumber = roundNumber,
        currentTurnColor = WHITE,
        phase = BackgammonPhase.AWAITING_ROLL,
        isOpeningRoll = true,
        statusText = "برای شروع بازی، تاس آغازین را بریزید"
    )

    fun nextRound(previous: BackgammonState): BackgammonState = createInitialState(
        whiteScore = previous.whiteScore,
        blackScore = previous.blackScore,
        roundNumber = previous.roundNumber + 1
    )

    fun resetMatch(): BackgammonState = createInitialState()

    fun pointCount(points: List<Int>, pointNum: Int): Int {
        if (pointNum !in 1..24) return 0
        return points[pointNum - 1]
    }

    fun playerCheckersOn(points: List<Int>, pointNum: Int, color: Int): Int {
        val v = pointCount(points, pointNum)
        return if (color == WHITE && v > 0) v else if (color == BLACK && v < 0) -v else 0
    }

    fun opponentCheckersOn(points: List<Int>, pointNum: Int, color: Int): Int {
        return playerCheckersOn(points, pointNum, -color)
    }

    fun barCount(state: BackgammonState, color: Int): Int =
        if (color == WHITE) state.whiteBar else state.blackBar

    fun borneOffCount(state: BackgammonState, color: Int): Int =
        if (color == WHITE) state.whiteBorneOff else state.blackBorneOff

    fun totalPips(state: BackgammonState, color: Int): Int {
        var total = barCount(state, color) * 25
        for (p in 1..24) {
            val cnt = playerCheckersOn(state.points, p, color)
            if (cnt > 0) {
                val dist = if (color == WHITE) p else 25 - p
                total += cnt * dist
            }
        }
        return total
    }

    fun isHomeBoardOnly(state: BackgammonState, color: Int): Boolean {
        if (barCount(state, color) > 0) return false
        return if (color == WHITE) {
            (7..24).all { playerCheckersOn(state.points, it, WHITE) == 0 }
        } else {
            (1..18).all { playerCheckersOn(state.points, it, BLACK) == 0 }
        }
    }

    fun colorNameFa(color: Int): String = if (color == WHITE) "سفید" else "مشکی"

    fun winTypeNameFa(multiplier: Int): String = when (multiplier) {
        3 -> "مارس سیاه (۳ امتیاز)"
        2 -> "مارس (۲ امتیاز)"
        else -> "برد عادی (۱ امتیاز)"
    }

    fun rollDice(
        state: BackgammonState,
        random: Random = Random.Default,
        forcedD1: Int? = null,
        forcedD2: Int? = null
    ): BackgammonState {
        if (state.phase != BackgammonPhase.AWAITING_ROLL) return state

        var d1 = forcedD1?.coerceIn(1, 6) ?: random.nextInt(1, 7)
        var d2 = forcedD2?.coerceIn(1, 6) ?: random.nextInt(1, 7)

        val starterColor: Int
        val remaining: List<Int>
        val rollAnnouncement: String

        if (state.isOpeningRoll) {
            while (d1 == d2) {
                d1 = random.nextInt(1, 7)
                d2 = random.nextInt(1, 7)
            }
            starterColor = if (d1 > d2) WHITE else BLACK
            remaining = listOf(d1, d2)
            rollAnnouncement = "تاس آغازین: سفید $d1 • مشکی $d2 — نوبت ${colorNameFa(starterColor)}"
        } else {
            starterColor = state.currentTurnColor
            remaining = if (d1 == d2) listOf(d1, d1, d1, d1) else listOf(d1, d2)
            rollAnnouncement = if (d1 == d2) {
                "جفت $d1 برای ${colorNameFa(starterColor)}"
            } else {
                "تاس ${colorNameFa(starterColor)}: $d1 و $d2"
            }
        }

        val rolledState = state.copy(
            currentTurnColor = starterColor,
            phase = BackgammonPhase.MOVING,
            isOpeningRoll = false,
            dice = listOf(d1, d2),
            remainingDice = remaining,
            turnHistory = emptyList(),
            turnRollNonce = state.turnRollNonce + 1,
            autoPassedMessage = null
        )

        val legalMoves = legalNextSteps(rolledState)
        return if (legalMoves.isEmpty()) {
            val nextColor = -starterColor
            rolledState.copy(
                currentTurnColor = nextColor,
                phase = BackgammonPhase.AWAITING_ROLL,
                remainingDice = emptyList(),
                turnHistory = emptyList(),
                statusText = "حرکتی برای ${colorNameFa(starterColor)} باز نیست • نوبت ${colorNameFa(nextColor)}",
                autoPassedMessage = "تاس $d1 و $d2 برای ${colorNameFa(starterColor)} حرکت قانونی نداشت"
            )
        } else {
            rolledState.copy(statusText = rollAnnouncement)
        }
    }

    /**
     * Generates raw single-die candidate steps without lookahead filtering.
     */
    fun rawSingleStepsForDie(state: BackgammonState, die: Int): List<BackgammonMoveStep> {
        if (die !in 1..6) return emptyList()
        val color = state.currentTurnColor
        val bar = barCount(state, color)
        val out = ArrayList<BackgammonMoveStep>()

        if (bar > 0) {
            val target = if (color == WHITE) 25 - die else die
            val opp = opponentCheckersOn(state.points, target, color)
            if (opp <= 1) {
                out += BackgammonMoveStep(
                    fromPoint = POINT_BAR,
                    toPoint = target,
                    die = die,
                    isHit = opp == 1
                )
            }
            return out
        }

        val canBearOff = isHomeBoardOnly(state, color)
        for (p in 1..24) {
            if (playerCheckersOn(state.points, p, color) <= 0) continue
            val target = if (color == WHITE) p - die else p + die
            if (target in 1..24) {
                val opp = opponentCheckersOn(state.points, target, color)
                if (opp <= 1) {
                    out += BackgammonMoveStep(
                        fromPoint = p,
                        toPoint = target,
                        die = die,
                        isHit = opp == 1
                    )
                }
            } else if (canBearOff) {
                val dist = if (color == WHITE) p else 25 - p
                if (dist == die) {
                    out += BackgammonMoveStep(
                        fromPoint = p,
                        toPoint = POINT_BEAR_OFF,
                        die = die,
                        isHit = false
                    )
                } else if (dist < die) {
                    val hasFurtherChecker = if (color == WHITE) {
                        ((p + 1)..6).any { playerCheckersOn(state.points, it, WHITE) > 0 }
                    } else {
                        (19 until p).any { playerCheckersOn(state.points, it, BLACK) > 0 }
                    }
                    if (!hasFurtherChecker) {
                        out += BackgammonMoveStep(
                            fromPoint = p,
                            toPoint = POINT_BEAR_OFF,
                            die = die,
                            isHit = false
                        )
                    }
                }
            }
        }
        return out
    }

    /**
     * Enforces official Backgammon rules:
     * 1. Mandatory re-entry from Bar.
     * 2. Maximum possible number of dice must be used this turn.
     * 3. If only 1 of 2 unequal dice can be played (not both), the higher die is mandatory.
     */
    fun legalNextSteps(state: BackgammonState): List<BackgammonMoveStep> {
        if (state.phase != BackgammonPhase.MOVING || state.remainingDice.isEmpty()) return emptyList()
        if (state.winnerColor != 0) return emptyList()

        val distinctDice = state.remainingDice.distinct()
        val allCandidates = ArrayList<Pair<BackgammonMoveStep, Int>>()
        var bestTotalDiceUsed = 0

        for (die in distinctDice) {
            val steps = rawSingleStepsForDie(state, die)
            for (step in steps) {
                val after = applyStepUnchecked(state, step)
                val remainingAfter = removeOneDie(state.remainingDice, die)
                val usedFromHere = when {
                    after.winnerColor != 0 -> state.remainingDice.size
                    remainingAfter.isEmpty() -> 1
                    else -> {
                        val memo = HashMap<Long, Int>()
                        1 + maxAdditionalDice(after, remainingAfter, memo, intArrayOf(0))
                    }
                }
                allCandidates += (step to usedFromHere)
                if (usedFromHere > bestTotalDiceUsed) {
                    bestTotalDiceUsed = usedFromHere
                }
            }
        }

        if (allCandidates.isEmpty()) return emptyList()
        var filtered = allCandidates.filter { it.second == bestTotalDiceUsed }.map { it.first }

        // Official higher-die rule when only 1 die out of 2 distinct dice can be played
        if (bestTotalDiceUsed == 1 && state.remainingDice.size == 2) {
            val a = state.remainingDice[0]
            val b = state.remainingDice[1]
            if (a != b) {
                val high = max(a, b)
                if (filtered.any { it.die == high }) {
                    filtered = filtered.filter { it.die == high }
                }
            }
        }

        return filtered
    }

    /**
     * Returns all destinations reachable in 1 or more consecutive steps using a single checker
     * starting from [fromPoint] (including Bar entry + subsequent slide!).
     */
    fun legalDestinationSequencesFrom(
        state: BackgammonState,
        fromPoint: Int
    ): Map<Int, List<BackgammonMoveStep>> {
        if (state.phase != BackgammonPhase.MOVING || state.remainingDice.isEmpty()) return emptyMap()

        val bestSequences = LinkedHashMap<Int, List<BackgammonMoveStep>>()

        fun dfs(
            curState: BackgammonState,
            currentOrigin: Int,
            prefix: List<BackgammonMoveStep>
        ) {
            val nextMoves = legalNextSteps(curState).filter { it.fromPoint == currentOrigin }
            for (step in nextMoves) {
                val seq = prefix + step
                val existing = bestSequences[step.toPoint]
                // Prefer shortest sequence (or one with fewer steps / hit) to reach that target
                if (existing == null || seq.size < existing.size) {
                    bestSequences[step.toPoint] = seq
                }
                if (step.toPoint in 1..24 && curState.remainingDice.size > 1) {
                    val after = applyStepInternal(curState, step)
                    if (after.winnerColor == 0 && after.remainingDice.isNotEmpty()) {
                        dfs(after, step.toPoint, seq)
                    }
                }
            }
        }

        dfs(state, fromPoint, emptyList())
        return bestSequences
    }

    fun applyMoveStep(state: BackgammonState, step: BackgammonMoveStep): BackgammonState {
        if (state.phase != BackgammonPhase.MOVING) return state
        val legal = legalNextSteps(state)
        val matched = legal.firstOrNull {
            it.fromPoint == step.fromPoint && it.toPoint == step.toPoint && it.die == step.die
        } ?: return state
        return finalizeStepTransition(applyStepInternal(state, matched))
    }

    fun applyMoveSequence(state: BackgammonState, steps: List<BackgammonMoveStep>): BackgammonState {
        if (steps.isEmpty() || state.phase != BackgammonPhase.MOVING) return state
        var cur = state
        var anyHit = false
        for (step in steps) {
            val legal = legalNextSteps(cur)
            val matched = legal.firstOrNull {
                it.fromPoint == step.fromPoint && it.toPoint == step.toPoint && it.die == step.die
            } ?: return state
            if (matched.isHit) anyHit = true
            cur = applyStepInternal(cur, matched)
            if (cur.winnerColor != 0) break
        }
        val spanned = cur.copy(
            lastMoveFrom = steps.first().fromPoint,
            lastMoveTo = steps.last().toPoint,
            lastMoveWasHit = anyHit
        )
        return finalizeStepTransition(spanned)
    }

    fun undoLastStep(state: BackgammonState): BackgammonState {
        if (state.phase != BackgammonPhase.MOVING && state.phase != BackgammonPhase.CONFIRMING_TURN) {
            return state
        }
        val snap = state.turnHistory.lastOrNull() ?: return state
        val rest = state.turnHistory.dropLast(1)
        return state.copy(
            points = snap.points,
            whiteBar = snap.whiteBar,
            blackBar = snap.blackBar,
            whiteBorneOff = snap.whiteBorneOff,
            blackBorneOff = snap.blackBorneOff,
            remainingDice = snap.remainingDice,
            turnHistory = rest,
            phase = BackgammonPhase.MOVING,
            lastMoveFrom = -1,
            lastMoveTo = -1,
            lastMoveWasHit = false,
            lastMoveNonce = state.lastMoveNonce,
            winnerColor = 0,
            winMultiplier = 0,
            statusText = "حرکت بازگردانی شد • ادامه نوبت ${colorNameFa(state.currentTurnColor)}"
        )
    }

    fun confirmTurn(state: BackgammonState): BackgammonState {
        if (state.phase != BackgammonPhase.CONFIRMING_TURN &&
            !(state.phase == BackgammonPhase.MOVING && legalNextSteps(state).isEmpty())
        ) {
            return state
        }
        val nextColor = -state.currentTurnColor
        return state.copy(
            currentTurnColor = nextColor,
            phase = BackgammonPhase.AWAITING_ROLL,
            remainingDice = emptyList(),
            turnHistory = emptyList(),
            autoPassedMessage = null,
            statusText = "نوبت ${colorNameFa(nextColor)} — تاس بریزید"
        )
    }

    /**
     * AI Bot: searches all distinct resulting turn boards from [state] and picks
     * the highest-scoring legal step sequence.
     */
    fun chooseBestTurnSequence(state: BackgammonState): List<BackgammonMoveStep> {
        if (state.phase != BackgammonPhase.MOVING || state.remainingDice.isEmpty()) return emptyList()
        val botColor = state.currentTurnColor

        var bestScore = Float.NEGATIVE_INFINITY
        var bestSeq: List<BackgammonMoveStep> = emptyList()
        val seenTerminalBoards = HashSet<Long>()
        val nodeCounter = intArrayOf(0)

        fun search(cur: BackgammonState, seq: List<BackgammonMoveStep>) {
            if (nodeCounter[0] > 700) return
            val next = legalNextSteps(cur)
            if (next.isEmpty() || cur.winnerColor != 0) {
                val hash = boardHash(cur)
                if (seenTerminalBoards.add(hash)) {
                    val eval = evaluateBoardFor(cur, botColor)
                    if (eval > bestScore) {
                        bestScore = eval
                        bestSeq = seq
                    }
                }
                return
            }

            // Dedup identical resulting sub-boards at the same remaining dice count
            val localSeen = HashSet<Long>()
            for (step in next) {
                nodeCounter[0]++
                val after = applyStepInternal(cur, step)
                val sig = boardHash(after) xor (after.remainingDice.hashCode().toLong() shl 17)
                if (localSeen.add(sig)) {
                    search(after, seq + step)
                }
            }
        }

        search(state, emptyList())
        return bestSeq
    }

    private fun evaluateBoardFor(state: BackgammonState, botColor: Int): Float {
        if (state.winnerColor == botColor) return 100_000f + state.winMultiplier * 1000f
        if (state.winnerColor == -botColor) return -100_000f

        var score = 0f
        score += borneOffCount(state, botColor) * 52f
        score -= borneOffCount(state, -botColor) * 45f
        score += barCount(state, -botColor) * 40f
        score -= barCount(state, botColor) * 46f

        val myPips = totalPips(state, botColor)
        val oppPips = totalPips(state, -botColor)
        score += (oppPips - myPips) * 0.35f

        var primeStreak = 0
        var maxPrime = 0
        for (p in 1..24) {
            val myCnt = playerCheckersOn(state.points, p, botColor)
            val distFromOff = if (botColor == WHITE) p else 25 - p
            if (myCnt >= 2) {
                primeStreak++
                if (primeStreak > maxPrime) maxPrime = primeStreak
                // Points 2..6 in home board & 5-point/bar point are prime real estate
                val pointWeight = when (distFromOff) {
                    5, 4 -> 26f
                    6, 3, 7 -> 21f
                    2, 8 -> 16f
                    1 -> 9f
                    else -> 11f
                }
                score += pointWeight
            } else {
                primeStreak = 0
                if (myCnt == 1) {
                    // Blot danger depends on whether opponent has checkers behind us within 1..12 pips
                    val directThreat = hasOpponentInRange(state, p, botColor, maxDist = 6)
                    val indirectThreat = hasOpponentInRange(state, p, botColor, maxDist = 12)
                    val penalty = when {
                        directThreat -> 26f + (25 - distFromOff) * 0.45f
                        indirectThreat -> 11f
                        else -> 3f
                    }
                    score -= penalty
                }
            }
        }
        score += maxPrime * maxPrime * 2.2f
        return score
    }

    private fun hasOpponentInRange(state: BackgammonState, targetPoint: Int, victimColor: Int, maxDist: Int): Boolean {
        val opp = -victimColor
        if (barCount(state, opp) > 0) {
            val entryDist = if (opp == WHITE) 25 - targetPoint else targetPoint
            if (entryDist in 1..6 && maxDist >= entryDist) return true
        }
        for (d in 1..maxDist) {
            val src = if (victimColor == WHITE) targetPoint - d else targetPoint + d
            if (src in 1..24 && playerCheckersOn(state.points, src, opp) > 0) {
                return true
            }
        }
        return false
    }

    private fun applyStepInternal(state: BackgammonState, step: BackgammonMoveStep): BackgammonState {
        val snap = BackgammonTurnSnapshot(
            points = state.points,
            whiteBar = state.whiteBar,
            blackBar = state.blackBar,
            whiteBorneOff = state.whiteBorneOff,
            blackBorneOff = state.blackBorneOff,
            remainingDice = state.remainingDice,
            lastMoveFrom = state.lastMoveFrom,
            lastMoveTo = state.lastMoveTo,
            lastMoveWasHit = state.lastMoveWasHit
        )
        val after = applyStepUnchecked(state, step)
        return after.copy(
            remainingDice = removeOneDie(state.remainingDice, step.die),
            turnHistory = state.turnHistory + snap,
            lastMoveFrom = step.fromPoint,
            lastMoveTo = step.toPoint,
            lastMoveWasHit = step.isHit,
            lastMoveNonce = state.lastMoveNonce + 1
        )
    }

    private fun finalizeStepTransition(state: BackgammonState): BackgammonState {
        if (state.winnerColor != 0) {
            val pts = state.winMultiplier.coerceAtLeast(1)
            val newWhiteScore = if (state.winnerColor == WHITE) state.whiteScore + pts else state.whiteScore
            val newBlackScore = if (state.winnerColor == BLACK) state.blackScore + pts else state.blackScore
            return state.copy(
                phase = BackgammonPhase.GAME_OVER,
                remainingDice = emptyList(),
                whiteScore = newWhiteScore,
                blackScore = newBlackScore,
                statusText = "${colorNameFa(state.winnerColor)} برنده شد! (${winTypeNameFa(pts)})"
            )
        }
        val nextLegal = legalNextSteps(state)
        return if (nextLegal.isEmpty()) {
            val exhaustedMsg = if (state.remainingDice.isNotEmpty()) {
                "ادامه حرکت ممکن نیست • نوبت را تایید کنید"
            } else {
                "تمام تاس‌ها بازی شدند • نوبت را تایید کنید"
            }
            state.copy(
                phase = BackgammonPhase.CONFIRMING_TURN,
                statusText = exhaustedMsg
            )
        } else {
            val diceLabel = state.remainingDice.joinToString(" و ")
            state.copy(
                phase = BackgammonPhase.MOVING,
                statusText = "تاس باقیمانده ${colorNameFa(state.currentTurnColor)}: $diceLabel"
            )
        }
    }

    private fun applyStepUnchecked(state: BackgammonState, step: BackgammonMoveStep): BackgammonState {
        val color = state.currentTurnColor
        val mutable = state.points.toMutableList()
        var wBar = state.whiteBar
        var bBar = state.blackBar
        var wOff = state.whiteBorneOff
        var bOff = state.blackBorneOff

        if (step.fromPoint == POINT_BAR) {
            if (color == WHITE) wBar = (wBar - 1).coerceAtLeast(0)
            else bBar = (bBar - 1).coerceAtLeast(0)
        } else if (step.fromPoint in 1..24) {
            mutable[step.fromPoint - 1] = mutable[step.fromPoint - 1] - color
        }

        if (step.toPoint == POINT_BEAR_OFF) {
            if (color == WHITE) wOff++ else bOff++
        } else if (step.toPoint in 1..24) {
            val targetIdx = step.toPoint - 1
            val currentVal = mutable[targetIdx]
            if ((color == WHITE && currentVal == -1) || (color == BLACK && currentVal == 1)) {
                mutable[targetIdx] = color
                if (color == WHITE) bBar++ else wBar++
            } else {
                mutable[targetIdx] = currentVal + color
            }
        }

        val winner = when {
            wOff >= 15 -> WHITE
            bOff >= 15 -> BLACK
            else -> 0
        }
        val mult = if (winner != 0) computeWinMultiplier(mutable, wBar, bBar, wOff, bOff, winner) else 0

        return state.copy(
            points = mutable,
            whiteBar = wBar,
            blackBar = bBar,
            whiteBorneOff = wOff,
            blackBorneOff = bOff,
            winnerColor = winner,
            winMultiplier = mult
        )
    }

    private fun computeWinMultiplier(
        points: List<Int>,
        wBar: Int,
        bBar: Int,
        wOff: Int,
        bOff: Int,
        winner: Int
    ): Int {
        val loserOff = if (winner == WHITE) bOff else wOff
        if (loserOff > 0) return 1
        val loser = -winner
        val loserBar = if (loser == WHITE) wBar else bBar
        if (loserBar > 0) return 3
        val loserInWinnerHome = if (winner == WHITE) {
            (1..6).any { playerCheckersOn(points, it, BLACK) > 0 }
        } else {
            (19..24).any { playerCheckersOn(points, it, WHITE) > 0 }
        }
        return if (loserInWinnerHome) 3 else 2
    }

    private fun maxAdditionalDice(
        state: BackgammonState,
        remainingDice: List<Int>,
        memo: MutableMap<Long, Int>,
        visitedCount: IntArray
    ): Int {
        if (remainingDice.isEmpty() || state.winnerColor != 0) return 0

        val diceSig = remainingDice.sorted().hashCode().toLong()
        val key = boardHash(state) xor (diceSig shl 32) xor (remainingDice.size.toLong() shl 49)
        memo[key]?.let { return it }

        if (visitedCount[0] > 1200) return 0
        visitedCount[0]++

        var best = 0
        val distinct = remainingDice.distinct()
        for (die in distinct) {
            val steps = rawSingleStepsForDie(state, die)
            for (step in steps) {
                val after = applyStepUnchecked(state, step)
                val nextDice = removeOneDie(remainingDice, die)
                val cand = if (after.winnerColor != 0) {
                    remainingDice.size
                } else {
                    1 + maxAdditionalDice(after, nextDice, memo, visitedCount)
                }
                if (cand > best) best = cand
                if (best == remainingDice.size) {
                    memo[key] = best
                    return best
                }
            }
        }
        memo[key] = best
        return best
    }

    private fun removeOneDie(dice: List<Int>, target: Int): List<Int> {
        var removed = false
        val out = ArrayList<Int>(dice.size)
        for (d in dice) {
            if (!removed && d == target) {
                removed = true
            } else {
                out += d
            }
        }
        return out
    }

    private fun boardHash(state: BackgammonState): Long {
        var h = 1469598103934665603L
        for (v in state.points) {
            h = (h xor (v + 31L)) * 1099511628211L
        }
        h = (h xor state.whiteBar.toLong()) * 1099511628211L
        h = (h xor (state.blackBar.toLong() shl 8)) * 1099511628211L
        h = (h xor (state.whiteBorneOff.toLong() shl 16)) * 1099511628211L
        h = (h xor (state.blackBorneOff.toLong() shl 24)) * 1099511628211L
        return h
    }

    fun isLegalStateConservation(state: BackgammonState): Boolean {
        val whiteOnBoard = (1..24).sumOf { playerCheckersOn(state.points, it, WHITE) }
        val blackOnBoard = (1..24).sumOf { playerCheckersOn(state.points, it, BLACK) }
        val purePoints = state.points.size == 24 && (1..24).all { p -> abs(state.points[p - 1]) <= 15 }
        return purePoints &&
            whiteOnBoard + state.whiteBar + state.whiteBorneOff == 15 &&
            blackOnBoard + state.blackBar + state.blackBorneOff == 15
    }
}
