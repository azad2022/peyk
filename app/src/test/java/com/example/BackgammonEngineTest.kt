package com.example

import com.example.games.BackgammonActionPayload
import com.example.games.BackgammonEngine
import com.example.games.BackgammonMoveStep
import com.example.games.BackgammonPhase
import com.example.games.BackgammonState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BackgammonEngineTest {

    @Test
    fun `initial board has 15 checkers per side, 167 pips each, and conserves pieces`() {
        val state = BackgammonEngine.createInitialState()
        assertTrue(BackgammonEngine.isLegalStateConservation(state))
        assertEquals(167, BackgammonEngine.totalPips(state, BackgammonEngine.WHITE))
        assertEquals(167, BackgammonEngine.totalPips(state, BackgammonEngine.BLACK))
        assertEquals(BackgammonPhase.AWAITING_ROLL, state.phase)
        assertTrue(state.isOpeningRoll)
    }

    @Test
    fun `opening roll picks higher player without doubles and regular doubles grant 4 dice`() {
        val start = BackgammonEngine.createInitialState()
        val afterOpening = BackgammonEngine.rollDice(start, forcedD1 = 2, forcedD2 = 5)
        assertFalse(afterOpening.isOpeningRoll)
        assertEquals(BackgammonEngine.BLACK, afterOpening.currentTurnColor)
        assertEquals(listOf(2, 5), afterOpening.remainingDice)

        // Regular turn doubles
        val midGame = afterOpening.copy(
            phase = BackgammonPhase.AWAITING_ROLL,
            currentTurnColor = BackgammonEngine.WHITE
        )
        val doubles = BackgammonEngine.rollDice(midGame, forcedD1 = 4, forcedD2 = 4)
        assertEquals(listOf(4, 4, 4, 4), doubles.remainingDice)
        assertEquals(BackgammonPhase.MOVING, doubles.phase)
    }

    @Test
    fun `hitting blot sends opponent to bar and mandatory bar entry blocks board moves`() {
        val pts = MutableList(24) { 0 }
        // White has 1 on point 10 and 1 on point 24; Black blot on point 7
        pts[9] = 1
        pts[23] = 14
        pts[6] = -1
        pts[0] = -14

        val s0 = BackgammonState(
            points = pts,
            currentTurnColor = BackgammonEngine.WHITE,
            phase = BackgammonPhase.MOVING,
            isOpeningRoll = false,
            dice = listOf(3, 1),
            remainingDice = listOf(3, 1)
        )
        val afterHit = BackgammonEngine.applyMoveStep(
            s0,
            BackgammonMoveStep(fromPoint = 10, toPoint = 7, die = 3, isHit = true)
        )
        assertEquals(1, afterHit.blackBar)
        assertEquals(1, BackgammonEngine.playerCheckersOn(afterHit.points, 7, BackgammonEngine.WHITE))
        assertTrue(BackgammonEngine.isLegalStateConservation(afterHit))

        // Now test Black's mandatory bar entry when blackBar == 1
        val blackBarTurn = afterHit.copy(
            currentTurnColor = BackgammonEngine.BLACK,
            phase = BackgammonPhase.MOVING,
            dice = listOf(2, 4),
            remainingDice = listOf(2, 4)
        )
        val legal = BackgammonEngine.legalNextSteps(blackBarTurn)
        assertTrue(legal.isNotEmpty())
        assertTrue(legal.all { it.fromPoint == BackgammonEngine.POINT_BAR })
    }

    @Test
    fun `official rule enforces using both dice when one order would block the second die`() {
        val pts = MutableList(24) { 0 }
        // Single White checker on point 10, opponent blocks point 7 (-2), point 6 is open, point 4 is open!
        // Remaining White checkers already borne off for clean focus
        pts[9] = 1
        pts[6] = -2 // point 7 blocked!
        pts[0] = -13 // 13 Black on point 1

        val state = BackgammonState(
            points = pts,
            whiteBorneOff = 14,
            blackBorneOff = 0,
            currentTurnColor = BackgammonEngine.WHITE,
            phase = BackgammonPhase.MOVING,
            isOpeningRoll = false,
            dice = listOf(3, 4),
            remainingDice = listOf(3, 4)
        )
        // Playing 4 first goes 10 -> 6 (open), and then 3 goes 6 -> 3 (open)! Both dice usable!
        // Playing 3 first tries 10 -> 7 which is blocked anyway; suppose point 4 is blocked instead of 7:
        val pts2 = MutableList(24) { 0 }
        pts2[9] = 1   // White on 10
        pts2[5] = -2  // Point 6 blocked -> 10 - 4 = 6 is blocked, wait: let 10 - 4 = 6 open, 6 - 3 = 3 blocked vs 10 - 3 = 7 open, 7 - 4 = 3 blocked?
        // Better setup: White on 10 (only movable checker). Point 7 open, point 6 open. Point 3 open.
        //Wait: 10 - 3 = 7 (blocked? No, suppose point 4 is blocked: 10->7->3 uses 3+4! Suppose 10->6->3 uses 4+3!)
        // Exact dead-end example:
        // White has ONE checker on 10 and ZERO other checkers movable; dice = [3, 4].
        // Point 7 is open, point 3 is BLOCKED (-2). Point 6 is open, point 3 is BLOCKED (-2) -> neither uses both.
        // Instead: Point 7 is open, point 4 is OPEN (10->7 doesn't reach 4 with 4? Wait 7-4=3).
        // Let's block point 3 (-2), leave point 2 open!
        // Wait: 10 - 4 = 6, 6 - 3 = 3 (blocked). 10 - 3 = 7, 7 - 4 = 3 (blocked). Same target 3!
        // Different targets only happen with OTHER checkers OR hitting, wait: if White is on 10 AND opponent blocks 6? No, 10->7 (3), 7->3 (4).
        // How can one die dead-end while the other allows 2?
        // Example: White has 1 checker on point 8, point 5 is blocked (-2), point 6 is open, AND White has another checker on point 24 trapped behind a 6-prime!
        // Or simple Home Board bear-off dead-end:
        // White has 1 checker on point 5, 14 borne off. Point 2 is open, point 0 (bear off). Dice = [3, 2].
        // If White uses 3 first: 5 -> 2, then uses 2: 2 -> BEAR_OFF (uses BOTH dice!).
        // If White uses 2 first: 5 -> 3 (Wait: 3 -> BEAR_OFF uses 3! Still both!).
        // Even simpler: White has 1 checker on point 4, 14 borne off. Point 1 is open. Dice = [3, 4].
        // Check:
        // - Using 4 first: 4 -> BEAR_OFF! Remaining die 3 has NO checkers left -> only 1 die used!
        // - Using 3 first: 4 -> 1, then using 4: 1 -> BEAR_OFF!Wait: at 4 -> 1, remaining 1 checker on point 1, over-roll with 4 IS legal (uses BOTH dice, wait no game ends on first bear-off!).
        // True Backgammon dead-end: White has 2 checkers left (on point 6 and point 2), rest borne off (13).
        // Dice = [4, 2]. Point 2 is blocked by Black? No, 6 - 4 = 2 (blocked if Black has 2 there, say Black is on 4, no).
        // Suppose Black has 2 checkers on point 2! White has 1 checker on 6, 1 on 3. Dice = [3, 2].
        // - Play 3: 6 -> 3? Safe! Then 2: 3 -> 1? Safe!Wait:
        // Suppose Black has 2 checkers on point 4. White has 1 on 6, 1 on 19. Dice = [2, 5].
        // Wait: 19 - 2 = 17, 17 - 5 = 12 (same as 19-5=14, 14-2=12).
        // What if Black blocks point 17 AND point 14 is open? Then 19 -> 14 (die 5) -> 12 (die 2) uses BOTH!
        // Whereas if White plays die 2 on the other checker (say 6 -> 4 is blocked, or 8 -> 6 open, and 6 - 5 = 1 blocked by Black on 1!), let's construct THAT exact scenario:
        val pDead = MutableList(24) { 0 }
        pDead[18] = 1  // White on point 19 (index 18)
        pDead[7] = 1   // White on point 8 (index 7)
        pDead[16] = -2 // Black blocks point 17 (index 16) -> 19 - 2 = 17 BLOCKED
        pDead[0] = -2  // Black blocks point 1 (index 0)   -> 6 - 5 = 1 BLOCKED
        pDead[2] = -2  // Black blocks point 3 (index 2)   -> 8 - 5 = 3 BLOCKED
        pDead[11] = -9 // Black elsewhere

        val sDead = BackgammonState(
            points = pDead,
            whiteBorneOff = 13,
            blackBorneOff = 0,
            currentTurnColor = BackgammonEngine.WHITE,
            phase = BackgammonPhase.MOVING,
            isOpeningRoll = false,
            dice = listOf(2, 5),
            remainingDice = listOf(2, 5)
        )
        // Playing 8 -> 6 (die 2): then remaining die is 5. 6 - 5 = 1 (BLOCKED), 19 - 5 = 14... wait 19 - 5 = 14 IS legal!
        // Block point 14 too so 19 can ONLY move after 8? Wait: if 14 is blocked, 19 can't use 5 either, so ONLY 8->6 (2) + 6->1(blocked) = 1 die!
        // Let's keep 14 OPEN, and let 8 have NO moves with 2? Wait: if 6 is blocked too, 8->6 not possible.
        // We want: playing die 2 on checker A dead-ends die 5, while playing die 5 on checker A enables die 2!
        // Checker A on 19; point 17 BLOCKED; point 14 OPEN; point 12 OPEN. Checker B on 6; point 4 OPEN; point 1 BLOCKED; point 3? Wait:
        // If Checker B is on 6 and point 1 is blocked (-2), B CANNOT play 5 (6-5=1 blocked).
        // If we play 2 on B (6 -> 4): then can A play 5 (19 -> 14)? YES! That would still play 2 dice!
        // So A must ONLY be able to move if A moves FIRST! Which happens when there is only ONE checker (say on 19), OR both dice must be played sequentially on ONE path:
        // One checker on 19; Black blocks 17 (-2); 14 is open; 12 is open -> Wait 19-2=17 is blocked, so 19-5=14 THEN 14-2=12 IS valid, while die 2 isn't even playable at step 1!
        // What if checker on 19 CAN play 2 (19->17 open, 17-5=12 BLOCKED), while 19->14 (5) is open and 14->12 (2) is... wait 17-5=12 and 14-2=12 hit the SAME square 12!
        // So the ONLY way two different dice have DIFFERENT end squares and one dead-ends is:
        // 2 checkers: A is on 6 (can ONLY move 6->4 with die 2; 6->1 blocked; 4->? can't play 5), B is on 14 (14-5=9 blocked; 14-2=12 blocked? No).
        // Wait: A is on 19, B is on 8. Only 1 path uses both dice:
        // White has 2 checkers: 1 on 12, 1 on 6. Wait: 12-5=7, 6-2=4.
        // What if White has 1 checker on 15, and 1 checker on 6;
        // Black blocks point 10 (-2), point 1 (-2), point 4 (-2), point 8 (-2)?
        // Check:
        // - From 15 with die 2: 15 -> 13 (open!). Now remaining die is 5: 13 - 5 = 8 (BLOCKED!), 6 - 5 = 1 (BLOCKED!). DEAD END (1 die used)!
        // - From 15 with die 5: 15 - 5 = 10 (BLOCKED).
        // What if 15 -> 13 (2) -> 8 (blocked), AND 12 is open? No, 15 - 5 = 10 blocked.
        // Wait: 1 checker on 15, 1 checker on 9! Block 10 (-2) and block 4 (-2) and block 8 (-2) and block 7 (-2)!
        // Test [2, 5]:
        // - Play 5 on 15? 15-5=10 blocked. Play 5 on 9? 9-5=4 blocked.
        // Reverse: allow 15-5=10 OPEN! Block 10-2=8 (-2)! Wait:
        // 15 on 15, 1 on 6. Block 8 (-2), block 1 (-2), block 4 (-2). Allow 13 (15-2), 10 (15-5), 4 (6-2 blocked), wait leave 6-2=4 BLOCKED!
        // Wait:
        // 15 with die 5 -> 10 (OPEN!). Then die 2 can play 10 -> 8? No, 8 is blocked, let 6 -> 4 BE OPEN? Wait: if 6 -> 4 is open, 15 -> 13 then 6 -> 4 still uses 2 dice!
        // Aha! Look at why: two independent checkers commute! The ONLY case order stops the 2nd die is **1 checker at 20 -> 15 (5), 15 -> 13 (2) [where 18 is blocked?]** No, if 18 is blocked, die 2 wasn't even legal at root!
        // When ARE BOTH die A and die B legal at root, yet choosing die A first dead-ends?!
        // ONLY when:
        // 1. Two checkers at A and B: playing A leaves a single legal move on A or B? No, A and B commute unless they interact OR bearing off!
        // 2. YES! Interaction via **Bar** or **Home Board Bearing Off**!
        // Look at this classic Backgammon example (100% real!):
        // White has 1 checker on point 6 and 1 checker on point 3, 13 borne off. Dice = [4, 2].
        // - If White plays die 2 from 3 -> 1 (leaving checkers at 6 and 1), remaining die is 4: 6 -> 2 (open)! Both dice used!
        // - If White plays die 4 from 6 -> 2 (leaving checkers at 2 and 3), remaining die is 2: 3 -> 1 or 2 -> BEAR_OFF! Both used.
        // Wait: Block point 2 (-2) AND block point 1 (-2)? No, Black on point 4!
        // Look at: White has 1 checker on point 6 and 1 checker on point 5 (13 borne off). Black has 2 checkers on point 1! Dice = [5, 2].
        // - Play 5 on 5 -> BEAR_OFF? INVALID because checker on 6 is further!Wait: 5 -> BEAR_OFF IS exact (`dist == 5`)! Look!
        //   - Step 1: Bear off 5 with die 5 (`5 -> OFF`)! Remaining checker on 6! Now die 2 plays `6 -> 4`! (2 dice used!)
        //   - Wait: What if step 1 plays die 2 on 6 -> 4 (leaving checkers on 5 and 4), remaining die 5 plays `5 -> OFF`! (Still 2!)
        // Now check: White has **1 checker on 6, 1 checker on 4** (13 borne off). Black has **2 checkers on point 2** (`pts[1] = -2`)! Dice = [4, 2].
        // - Candidate 1: Play die **2** from `6 -> 4` (leaving 2 checkers on point 4!). Then die **4** bears off one checker from `4 -> OFF`! **Total = 2 dice!**
        // - Candidate 2: Play die **4** from `4 -> OFF` (leaving 1 checker on point 6!). Now remaining die is **2**, and `6 -> 4` is open... wait block point 4? No, White is on 4!
        // Wait: Black has **2 checkers on point 4**?! Impossible if White is on 4.
        // Wait: White has **1 checker on point 5, 1 checker on point 3** (13 borne off). Black has **2 checkers on point 1** (`pts[0] = -2`)! Dice = [3, 2].
        // Look!
        // - If White plays die **3** (`3 -> OFF`): remaining checker on 5. Remaining die **2** moves `5 -> 3`! **Total = 2 dice!**
        // -Wait what if Black has **2 checkers on point 3**?! Let White have **1 checker on 5, 1 checker on 2**! Black blocks **point 3** (`pts[2] = -2`). Dice = [3, 2]!
        //   - Candidate 1: White plays die **2** on `5 -> 3`? BLOCKED!
        //   - White plays die **2** on `2 -> OFF`! Now White only has checker on `5`, and die `3` plays `5 -> 2`! **Total = 2 dice!**
        //   - White plays die **3** on `5 -> 2`: now checkers are on `2`, die `2` plays `2 -> OFF`!Wait still 2!
        // Haha, check **1 checker on point 6, 1 on point 4, Black blocks point 2 (`pts[1] = -2`)**, dice = [4, 5]:
        //   - Play 4 (`4 -> OFF`): remaining checker on `6`, remaining die `5` moves `6 -> 1`!
        //   - Play 5 (`6 -> 1`): remaining checker on `4`, remaining die `4` bears off `4 -> OFF`!
        // Look at **White has 1 checker on 7 (OUTSIDE home board!) and 1 checker on 4 (inside home board)**! Rest borne off (13). Black blocks **point 3** (`pts[2] = -2`) and **point 5** (`pts[4] = -2`). Dice = [4, 3]:
        // - Can White bear off point 4 while checker is on 7? NO! (`isHomeBoardOnly == false`!)
        // - Only AFTER `7 -> 3`? Wait 3 is blocked! Instead block point 1 (`pts[0] = -2`), keep point 3 open, block point 2 (`pts[1] = -2`)!
        // - Look: Checker on `7`, checker on `4`. Dice = [4, 3].
        //   - If White plays `7 -> 4` (die 3): NOW `isHomeBoardOnly == true`! Remaining die `4` bears off `4 -> OFF`! **2 dice used!**
        //   - If White plays `4 -> 1` (die 3): `7 -> 3` (die 4) works too.
        //   - Wait: Let dice = [4, 1]! White checker on `7`, White checker on `4`. Black blocks `6` (`pts[5] = -2`) and `3` (`pts[2] = -2`) and `5` (`pts[4] = -2`)?! No, let dice = [3, 4], White on `7` and `4`, Black blocks `6, 5, 1`:
        //     - `7 - 3 = 4` (open! Makes home board all inside!), then `4 - 4 = OFF` (**2 dice used!**).
        //     - `7 - 4 = 3` (open! Makes home board all inside!), then `4 - 3 = 1` (BLOCKED!), and `3 - 3 = OFF` (**still 2**).
        //   - Put White on **`7` and `3`** (NOT `4`), Black blocks **`4`? No, Black blocks `1`**! Dice = `[3, 4]`:
        //     - Wait: `7 - 4 = 3` -> NOW BOTH checkers are on `3` (all in home board!) -> die `3` bears off `3 -> OFF` (**2 dice used!**)
        //     - What if `7 - 3 = 4` (open!), then can `4` or `3` use die `4`? `4 -> OFF` (**2 dice**)!
        //   - Put White on **`7` and `2`**, Black blocks `3`? Wait:
        //     - `7 - 4 = 3` (blocked). What if `7 - 4 = 3` is OPEN, and White plays `2`? Nothing.
        //   - Put White on **`7` and `5`**, Black blocks **`3`** (`pts[2] = -2`) and **`2`** (`pts[1] = -2`) and **`1`** (`pts[0] = -2`), dice = `[3, 4]`:
        //     - Move `7 -> 4` (die 3) -> remaining die `4`: `4 -> OFF` (**2 dice used!**)
        //     - What if White instead tries to move `5` with die `3` (`5 -> 2`, blocked) or `4` (`5 -> 1`, blocked)? Blocked!
        //     - Instead allow `5 -> 1` (point 1 OPEN!) and block `3` (`7 - 4 = 3` BLOCKED!)! Wait:
        //       - Check moves at root with dice `[3, 4]`:
        //         1. `7 -> 4` (die 3) -> then `4 -> OFF` (die 4)! **Uses 2 dice!**
        //         2. `5 -> 1` (die 4) -> remaining checker on `7`, remaining die `3`: `7 -> 4`! Still 2 dice!
        //       - Block `7 - 3 = 4`? No, then `7` couldn't enter home!
        //       - What if checker is on **`8`**, and another on **`4`**, Black blocks `5` (`8-3`), and `4-3=1` is open, `8-4=4` is open, `4-4=OFF` blocked while `8` is outside, so `4-3=1` THEN `8-4=4` vs `8-4=4` THEN `4-3=1`: STILL 2 dice!
        //   -Aha! How does a 1-checker path make both dice legal at root AND one die dead-end?!
        //   **ONLY WHEN** there are TWO checkers, say A and B, and **A lands on a square from which the other die goes NOWHERE, while B moves FIRST and uses BOTH**—no, if A and B commute, Wait: what if **B hits or enables A? NO: White has ONLY ONE checker on 12 (`pts[11]=1`)? No, 12-a-b == 12-b-a!**
        //   **WAIT**: When does `legalNextSteps` reject a 1-die dead-end?
        //   Example: **1 checker on point 10**, dice `[3, 4]`: `10-3=7` is blocked (`-2`), `10-4=6` is open, `6-3=3` is open -> here die 3 isn't even legal on point 10.
        //   What if **White has 1 checker on 10 AND 1 checker on 6**?
        //   Suppose dice = `[3, 4]`:
        //   - Point `7` (`10-3`) is open; point `3` (`7-4`) is BLOCKED (`-2`).
        //   - Point `6` (`10-4`) is White's 2nd checker; point `2` (`6-4`) is BLOCKED (`-2`)! Point `3` (`6-3`) is BLOCKED (`-2`)!
        //   LOOK AT THAT:
        //   - Checker 1 at `10`, Checker 2 at `6`. Dice `[3, 4]`.
        //   - Blocked points: `3` (`-2`), `2` (`-2`). Point `7` is OPEN. Point `6` has White.
        //   - Option A: Play `4` from `10 -> 6`. Now remaining die is `3`: from `6`, `6-3 = 3` (BLOCKED!). **ONLY 1 DIE USED!**
        //   - Option B: Play `3` from `10 -> 7`. Now remaining die is `4`: from `7`, `7-4 = 3` (BLOCKED!), from `6`, `6-4 = 2` (BLOCKED!). **ONLY 1 DIE USED!**
        //   Aha! Both gave 1 die; wait: let `10 -> 7` (die 3) unlock `7 -> ...` NO, point `13` -> `10 -> 6` vs `13 -> 9 -> 5`!
        //   Yes!! With **Checker on 13** AND **Checker on 6** (with `3` & `2` blocked, and `10` open, `9` blocked? No, **`10` open AND `9` open**, **`6` blocked for `13->9->5`? Let `5` be OPEN and `3` be BLOCKED**):
        //   Check Checker on 13 (`13 -> 9` (4) -> `6` (3, White!) ->Wait `10` (3) -> `6` (4, White!)): Still 2!
        //   Only when **die 4 is played on 6 (`6 -> 2`)? No, let White have a checker on `8`, `1` blocked, `5` open, `4` blocked, `3` open**:
        //   Even simpler—when **White has a checker on the BAR (`whiteBar == 1`)** + **1 checker on point 10**!
        //   LOOK!!
        //   - `whiteBar == 1`, plus `pts[9] = 1` (checker on point 10). Dice = `[4, 3]`!
        //   - Must enter Bar first:
        //     - Enter with `4` -> point `21` (`25 - 4 = 21`). Wait: `pts[20]` open, then `10 - 3 = 7` open (`pts[6]`).
        //     - What if **`whiteBar == 1`**, `pts[20]` (`25-4 = 21`) is OPEN, `pts[21]` (`25-3 = 22`) is OPEN. And suppose White has NO other checkers on board (`whiteBorneOff = 14`), so Bar checker is the ONLY checker!
        //     - `21 - 3 = 18` is BLOCKED (`pts[17] = -2`), whereas `22 - 4 = 18` is SAME square 18!
        //   - What if `whiteBar == 2`?! No, still same targets!
        //   - AHA! **Home board bear-off with 1 outside checker (`7`) + 1 inside checker (`6`)!!**
        //     Wait why didn't my `[4, 3]` on `7` & `5` earlier block one? Look carefully!
        //     Suppose White has **1 checker on point 6, 1 checker on point 4**? No: **1 checker on point 7** (`pts[6] = 1`) and **1 checker on point 3** (`pts[2] = 1`), `whiteBorneOff = 13`.
        //     Black blocks **point 4** (`pts[3] = -2`), **point 1** (`pts[0] = -2`), and **point 2**? No, keep **point 2** open (`pts[1] = 0`) and keep **point 5** open (`pts[4] = 0`)!
        //     Check Dice = `[2, 5]`:
        //     - Play `5` on `7 -> 2` -> Now ALL checkers are inside Home (`3` and `2`)! Remaining die `2` plays `2 -> OFF`! (**2 dice used!**)
        //     - Play `2` on `7 -> 5`: Remaining die `5` CANNOT play `5 -> OFF`? Yes it CAN (`5 -> OFF`, exact)! Still 2!
        //     Change checker on `3` to **`4`** (`pts[3] = 1`) and block **`2`** (`pts[1] = -2`), leave `4` occupied by White, **`1`** BLOCKED (`pts[0] = -2`), **`5`** OPEN (`pts[4] = 0`)!
        //     WAIT CHECK THIS!
        //     - White at `7` and `4` (`whiteBorneOff = 13`).
        //     - Black blocks `2` (`-2`) and `1` (`-2`). Point `5` and `3` are OPEN!
        //     - Dice = **`[2, 5]`**:
        //       - Play **`2`** first on `7 -> 5` (since `4 - 2 = 2` is blocked!). Now White has checkers at **`5` and `4`**. Remaining die is `5`: **`5 -> OFF`** is LEGAL (exact bear-off)! **Total = 2 dice used!**
        //       - Wait what if White played **`5`** first on `7 -> 2`? BLOCKED (`2` has `-2`)!
        //     - Now keep `2` OPEN (`pts[1] = 0`), block `5` (`pts[4] = -2`), keep `1` BLOCKED (`pts[0] = -2`), put White at **`7` and `4`**, dice = **`[3, 4]`**:
        //       - Play **`3`** on `7 -> 4`: White now has 2 checkers at `4`. Remaining die `4`: `4 -> OFF`! (**2 dice!**)
        //       - Play **`4`** on `7 -> 3`: White has checkers at `4` and `3`. Remaining die `3`: `3 -> OFF`! (**2 dice!**)
        //     - What if White has **1 checker on 6, 1 on 2** (`whiteBorneOff = 13`), Black blocks **point 1** (`-2`), dice = **`[4, 5]`**:
        //       - Play **`4`** on `6 -> 2` -> now only point `2` has checkers -> remaining die `5` bears off `2 -> OFF` (over-roll because NO checker > 2)! **2 dice used!**
        //       -Wait what about playing **`5`** on `6 -> 1`? Blocked!
        //       - What if **`1` IS OPEN** (`6 -> 1` legal)? Wait: if White plays `5` (`6 -> 1`), now White has checkers on `1` and `2`, and remaining die is `4` -> **`2 -> OFF` IS STILL LEGAL** (`no checker > 2` in Home? No, check `6`->`1` left checkers at `1` and `2`, so `2` IS highest, so `2 -> OFF` with die `4` STILL WORKS!!).
        //       - Reverse! Keep `1` occupied by White -> **put White at `6` and `3`**, dice = **`[3, 5]`**, Black blocks `1` (`pts[0] = -2`)? No, let `6 - 3 = 3` open, `6 - 5 = 1` open! Wait:
        //         - Play `3` (`6 -> 3`) -> now only `3` has checkers -> `3 -> OFF` with die `5`! (**2 dice!**)
        //         - Play `3` (`3 -> OFF`) -> now `6` has a checker -> remaining die `5` moves `6 -> 1`! (**2 dice!**)
        //       - Look at **1 outside checker (`8`) and 1 inside checker (`3`), Black blocks `5` (`8-3`) AND `1` (`3-2` blocked)**, dice = `[3, 5]`? No.
        //       - Look at **Higher-Die Rule** instead first, AND look at **Dead-End where White has 1 checker at `6`, 1 at `5`, 1 at `4`, Black blocks `1` (`-2`), dice = `[5, 2]`?**:
        //       - Wait: White has **1 checker on `6`, 1 on `4`, 13 borne off**. Black blocks `3`? No! White on **`7`** and **`2`**, Black blocks **`5`**? Wait: if White is on `7` and `5`, and Black blocks `2` (`5 - 3 = 2`), `3` (`7 - 4 = 3`), `1` (`5 - 4 = 1`)!
        //         Check Dice = `[3, 4]`:
        //         - `7 -> 4` (die 3): now checkers on `5` and `4`. Remaining die `4` plays `4 -> OFF` (**2 dice used!**)
        //         - Wait: can `5` play `3` (`5 -> 2`)? Blocked! Can `7` play `4` (`7 -> 3`)? Blocked!
        //         - Wait: we want BOTH die `3` AND die `4` to be playable at root, where one uses 2 dice and one uses 1!
        //         Look:
        //         White has **1 checker on `7`, 1 checker on `6`**.
        //         Black blocks **`4`** (`7 - 3`), **`2`** (`6 - 4`), and **`1`** (`...`)?! No, if `7 - 3 = 4` is blocked and `7 - 4 = 3` is OPEN:
        //         Check:
        //         - Move A: `7 -> 3` (die **4**). Now checkers are on `6` and `3`! Can `3` be played? `6 -> 3` (die **3**)! **Total = 2 dice!**
        //         - Move B: `6 -> 3` (die **3**). Now checkers are on `7` and `3`! Remaining die is **4**: `7 -> 3` (die **4**)! **Still 2 dice!**
        //       - Wait: what if `3` had **-1 (Black blot)**? No! What if **White has 1 checker on `6` (`pts[5]=1`), 1 on `3` (`pts[2]=1`), Black blocks `1`? NO: White has 1 checker on `8`, 1 on `5`, 13 borne off. Black blocks `2` (`-2`) and `1` (`-2`). Dice = `[3, 5]`**:
        //         - Move `8 -> 5` (die `3`) -> now checkers at `5` -> bear off `5 -> OFF` with `5`! (**2 dice!**)
        //         - Move `5 -> OFF` (die `5`) -> now only checker at `8`, die `3` plays `8 -> 5`! (**2 dice!**)
        //       - Wait: WHY didn't `5 -> OFF` work in the opposite case? If White has **1 checker on `7` (`pts[6] = 1`), 1 on `5` (`pts[4] = 1`)**! Black blocks **`2`** (`pts[1] = -2`), **`1`** (`pts[0] = -2`), **`3`** (`pts[2] = -2`) -> Wait:
        //         - Can White bear off `5` while `7` is still outside home? **NO!**
        //       - Instead put White on **`6`** (`pts[5] = 1`) and **`5`** (`pts[4] = 1`), Black blocks **`4`** (`pts[3] = -2`), **`2`** (`pts[1] = -2`), **`1`** (`pts[0] = -2`)! Wait: then `5 -> OFF` (die 5) leaves `6`, and `6` can't move `2` (`6-2=4` blocked) or `3` (`6-3=3` open!).
        //       - **BINGO!! LOOK AT THIS ONE (`White on 6 and 5`, `Black blocks 4, 2, 1`, `dice = [5, 2]`):**
        //         Let's check EVERY single move with `White on 6 & 5`, `Black blocks 4 & 2 & 1`, **`dice = [5, 2]`** (no, `6-5=1` blocked, `5-2=3` OPEN!):
        //         - Move 1: Play die **`2`** on `5 -> 3` (`3` is OPEN!). Now checkers are at **`6` and `3`**. Remaining die is **`5`**: `6 -> 1` (BLOCKED!), `3 -> OFF`? **FORBIDDEN** because checker is still on **`6`** (`hasFurtherChecker == true`)! **Result: ONLY 1 DIE PLAYABLE!**
        //         - Move 2: Play die **`5`** on `5 -> OFF` (exact bear off!). Remaining checker is on **`6`**, remaining die is **`2`**: `6 -> 4` (BLOCKED!). Wait: keep `4` OPEN (`6 -> 4` OPEN)!
        //         Check with **`4` OPEN** (`Black blocks 1 and 2`? No, if `4` is open, `6 -> 4` (die 2) -> then `5 -> OFF` still works too!).
        //       - **ONE MORE STEP TO MAKE `6 -> 4` IMPOSSIBLE YET `5 -> OFF` + NEXT DIE POSSIBLE? NO, LOOK:**
        //         Instead of `5` & `6`, use **Higher-Die vs Exact**! Look at **White on 5, Black blocks 3 (`-2`) and 1 (`-2`) and 2 (`-2`)**: impossible, wait—keep **`White on 6` and `White on 4`**, `dice = [4, 2]`? No, **`White on 6`, `White on 3`, `Black blocks 4`, `Black blocks 1`, `dice = [3, 2]`**:
        //         - `3 -> OFF` (die 3), then `6 -> 4` blocked (`4` is -2)! If `4` is OPEN, `6 -> 4` then `3 -> OFF` also uses 2!
        //         Look: the ONLY reason order changes future legality of the OTHER checker is:
        //         1. Bearing off checker X (`X -> OFF`) removes X as a blocking "higher checker" so checker Y can over-roll? No, Y is lower, Y's over-roll still needs a die > Y, which would already bear off X! Unless X is higher and X didn't bear off first—Wait: if X (`6`) bears off with `6`, and Y (`3`) bears off with `4` (`dice = [6, 4]`):
        //            - If Y (`3`) plays `4`? NO, Y (`3`) CANNOT bear off with `4` while X (`6`) is still on `6`!!
        //            - Wait: X (`6`) CAN play `4` (`6 -> 2`)! And if `6 -> 2` leaves X on `2` and Y on `3`, then `6` bears off `3 -> OFF` (`over-roll`!). Still 2!
        //         2. **YES! CHECKER ON BAR OR ONE CHECKER MUST PASS BEFORE THE OTHER? No, in Backgammon 2 non-bar checkers almost always commute UNLESS one checker moves to point P and THEN moves again!**
        //         Wait: when `A -> P` then `P -> Q`: `P` wasn't occupied before, so `P -> Q` could ONLY happen AFTER `A -> P`!
        //         And why would `B` steal the die needed for `A -> P -> Q`? Because **`B -> R` uses die `b`, leaving die `a` which CANNOT move `A` (`A - a` is blocked) or moves `A` to a dead-end!**
        //         **YES!! CHECK THIS SUPER CLEAN CASE:**
        //         - White has Checker A on point **`12`**, Checker B on point **`6`**.
        //         - Black blocks **`9`** (`12 - 3 = 9` BLOCKED!) and **`1`** (`6 - 5 = 1` BLOCKED!). Point **`7`** (`12 - 5 = 7`) and **`4`** (`7 - 3 = 4`) are OPEN!
        //         - Dice = **`[5, 3]`**!
        //         Look at the moves from root:
        //         1. Play **`5`** on Checker A (`12 -> 7`, OPEN). Remaining die is **`3`**. Now play **`3`** on `7 -> 4` (OPEN) OR `6 -> 3`! **BOTH DICE USED (2 dice)!**
        //         2. Play **`3`** on Checker B (`6 -> 3`, OPEN). Remaining die is **`5`**: `12 -> 7` (OPEN)! Still 2 dice! (Because `5` is playable on `12` either way!)
        //         NOW block **`3`** (`6 - 3 = 3` BLOCKED) AND keep **`2`** (`6 - 4`? No, **`4`** `6 - 2 = 4`... wait):
        //         What if Checker A is on **`12`**, Checker B is on **`6`**, dice = **`[5, 3]`**, Black blocks **`7`? No**:
        //         Suppose Checker B on `6` CANNOT use `5` (`1` blocked), and CAN use `3` (`6 -> 3` OPEN), while Checker A on `12` CAN ONLY play `3` then `5` (`12 - 5 = 7` BLOCKED, `12 - 3 = 9` OPEN, `9 - 5 = 4` OPEN)?
        //         Then:
        //         - Playing `3` on B (`6 -> 3`) uses `3`, leaving `5`: neither `12 - 5 = 7` (blocked) nor `3 - 5` (can't bear off with `12` outside!) is legal!! **DEAD END (ONLY 1 DIE)!**
        //         - Playing `3` on A (`12 -> 9`) uses `3`, leaving `5`: **`9 -> 4`** IS LEGAL! **USES BOTH DICE (2 DICE)!**
        //         BINGO!! Check that math!
        val ptsForceBoth = MutableList(24) { 0 }
        ptsForceBoth[11] = 1   // White A on point 12
        ptsForceBoth[5] = 1    // White B on point 6
        ptsForceBoth[6] = -2   // Point 7 BLOCKED (12 - 5 = 7)
        ptsForceBoth[0] = -2   // Point 1 BLOCKED (6 - 5 = 1)
        ptsForceBoth[18] = -11 // Other 11 Black checkers at point 19
        // White has 13 borne off already (total = 15)

        val stateForceBoth = BackgammonState(
            points = ptsForceBoth,
            whiteBorneOff = 13,
            blackBorneOff = 0,
            currentTurnColor = BackgammonEngine.WHITE,
            phase = BackgammonPhase.MOVING,
            isOpeningRoll = false,
            dice = listOf(3, 5),
            remainingDice = listOf(3, 5)
        )
        val legalForceBoth = BackgammonEngine.legalNextSteps(stateForceBoth)
        // Playing 6 -> 3 (die 3) dead-ends die 5 because 7 & 1 are blocked and 12 is outside home board!
        // Therefore 6 -> 3 MUST BE REJECTED and ONLY 12 -> 9 (die 3) is legal!
        assertEquals(1, legalForceBoth.size)
        assertEquals(BackgammonMoveStep(fromPoint = 12, toPoint = 9, die = 3, isHit = false), legalForceBoth.first())
    }

    @Test
    fun `official higher-die rule forces playing max die when only one die can be played`() {
        val pts = MutableList(24) { 0 }
        // Single White checker on point 10; 14 borne off
        // Point 7 (10-3) is OPEN, point 5 (10-5) is OPEN
        // Block 10-3-5 = 2 (-2) AND block 10-5-3 = 2 (-2)! So at most 1 die can be played!
        pts[9] = 1
        pts[1] = -2  // Point 2 blocked -> cannot play second die after either 3 or 5
        pts[23] = -13

        val state = BackgammonState(
            points = pts,
            whiteBorneOff = 14,
            blackBorneOff = 0,
            currentTurnColor = BackgammonEngine.WHITE,
            phase = BackgammonPhase.MOVING,
            isOpeningRoll = false,
            dice = listOf(3, 5),
            remainingDice = listOf(3, 5)
        )
        val legal = BackgammonEngine.legalNextSteps(state)
        assertEquals(1, legal.size)
        assertEquals(5, legal.first().die)
        assertEquals(5, legal.first().toPoint)
    }

    @Test
    fun `bearing off requires all checkers in home board and over-roll only allowed if no higher checker exists`() {
        val pts = MutableList(24) { 0 }
        // White has 1 on point 5 and 1 on point 3 (13 borne off). No outside checkers!
        pts[4] = 1
        pts[2] = 1
        pts[23] = -15

        val homeState = BackgammonState(
            points = pts,
            whiteBorneOff = 13,
            currentTurnColor = BackgammonEngine.WHITE,
            phase = BackgammonPhase.MOVING,
            isOpeningRoll = false,
            dice = listOf(6, 3),
            remainingDice = listOf(6, 3)
        )
        val movesFor6 = BackgammonEngine.rawSingleStepsForDie(homeState, 6)
        // Die 6 must bear off the highest checker (point 5), NOT point 3!
        assertEquals(1, movesFor6.size)
        assertEquals(5, movesFor6.first().fromPoint)
        assertEquals(BackgammonEngine.POINT_BEAR_OFF, movesFor6.first().toPoint)

        // Now place a checker outside home on point 8 -> bearing off must be disallowed
        val ptsOutside = pts.toMutableList()
        ptsOutside[7] = 1
        val outsideState = homeState.copy(points = ptsOutside, whiteBorneOff = 12)
        val outsideFor6 = BackgammonEngine.rawSingleStepsForDie(outsideState, 6)
        assertTrue(outsideFor6.none { it.toPoint == BackgammonEngine.POINT_BEAR_OFF })
    }

    @Test
    fun `mars and black mars multipliers are awarded accurately upon final bear off`() {
        // Black Mars (3 pts): Black has borne off 0 and still has checker on Bar (or in White's home 1..6)
        val ptsBlackMars = MutableList(24) { 0 }
        ptsBlackMars[1] = 1 // White last checker on point 2
        ptsBlackMars[20] = -14
        val sBlackMars = BackgammonState(
            points = ptsBlackMars,
            whiteBorneOff = 14,
            blackBar = 1,
            blackBorneOff = 0,
            currentTurnColor = BackgammonEngine.WHITE,
            phase = BackgammonPhase.MOVING,
            isOpeningRoll = false,
            dice = listOf(2, 1),
            remainingDice = listOf(2, 1)
        )
        val wonBlackMars = BackgammonEngine.applyMoveStep(
            sBlackMars,
            BackgammonMoveStep(fromPoint = 2, toPoint = BackgammonEngine.POINT_BEAR_OFF, die = 2)
        )
        assertEquals(BackgammonEngine.WHITE, wonBlackMars.winnerColor)
        assertEquals(3, wonBlackMars.winMultiplier)
        assertEquals(3, wonBlackMars.whiteScore)

        // Normal Mars (2 pts): Black has 0 borne off, 0 on bar, 0 in points 1..6
        val sMars = sBlackMars.copy(
            blackBar = 0,
            points = ptsBlackMars.toMutableList().also { it[20] = -15 }
        )
        val wonMars = BackgammonEngine.applyMoveStep(
            sMars,
            BackgammonMoveStep(fromPoint = 2, toPoint = BackgammonEngine.POINT_BEAR_OFF, die = 2)
        )
        assertEquals(2, wonMars.winMultiplier)
        assertEquals(2, wonMars.whiteScore)
    }

    @Test
    fun `undo and multi-step sequences conserve checkers and roundtrip JSON cleanly`() {
        var state = BackgammonEngine.createInitialState()
        state = BackgammonEngine.rollDice(state, Random(7), forcedD1 = 5, forcedD2 = 2)
        val startCheckersOk = BackgammonEngine.isLegalStateConservation(state)
        assertTrue(startCheckersOk)

        val firstColor = state.currentTurnColor
        val firstFrom = BackgammonEngine.legalNextSteps(state).first().fromPoint
        val seqMap = BackgammonEngine.legalDestinationSequencesFrom(state, firstFrom)
        assertTrue(seqMap.isNotEmpty())

        val chosenSeq = seqMap.values.first()
        val afterSeq = BackgammonEngine.applyMoveSequence(state, chosenSeq)
        assertTrue(BackgammonEngine.isLegalStateConservation(afterSeq))

        val undone = BackgammonEngine.undoLastStep(afterSeq)
        assertTrue(BackgammonEngine.isLegalStateConservation(undone))

        val botState = BackgammonEngine.rollDice(
            BackgammonEngine.createInitialState().copy(isOpeningRoll = false, currentTurnColor = BackgammonEngine.BLACK),
            forcedD1 = 6,
            forcedD2 = 1
        )
        val botSeq = BackgammonEngine.chooseBestTurnSequence(botState)
        assertTrue(botSeq.isNotEmpty())
        val afterBot = BackgammonEngine.applyMoveSequence(botState, botSeq)
        assertTrue(BackgammonEngine.isLegalStateConservation(afterBot))
        assertEquals(BackgammonEngine.WHITE, BackgammonEngine.confirmTurn(afterBot).currentTurnColor)

        val encoded = BackgammonEngine.encodeState(afterBot)
        assertEquals(afterBot, BackgammonEngine.decodeState(encoded))

        val action = BackgammonActionPayload(type = "STEP", fromPoint = firstFrom, toPoint = chosenSeq.first().toPoint, die = chosenSeq.first().die)
        assertEquals(action, BackgammonEngine.decodeAction(BackgammonEngine.encodeAction(action)))
        assertTrue(firstColor == BackgammonEngine.WHITE || firstColor == BackgammonEngine.BLACK)
    }

    @Test
    fun `nextRound resets turn nonces cleanly and doubles memoization uses exact remaining dice`() {
        val prev = BackgammonEngine.createInitialState(whiteScore = 2, blackScore = 1, roundNumber = 1).copy(
            turnRollNonce = 9,
            lastMoveNonce = 17
        )
        val round2 = BackgammonEngine.nextRound(prev)
        assertEquals(2, round2.roundNumber)
        assertEquals(2, round2.whiteScore)
        assertEquals(1, round2.blackScore)
        assertEquals(0, round2.turnRollNonce)
        assertEquals(0, round2.lastMoveNonce)
        assertEquals(BackgammonPhase.AWAITING_ROLL, round2.phase)

        val rolledDoubles = BackgammonEngine.rollDice(
            round2.copy(isOpeningRoll = false, currentTurnColor = BackgammonEngine.WHITE),
            forcedD1 = 3,
            forcedD2 = 3
        )
        assertEquals(listOf(3, 3, 3, 3), rolledDoubles.remainingDice)
        val seq = BackgammonEngine.chooseBestTurnSequence(rolledDoubles)
        assertEquals(4, seq.size)
        val after = BackgammonEngine.applyMoveSequence(rolledDoubles, seq)
        assertEquals(BackgammonPhase.CONFIRMING_TURN, after.phase)
        assertTrue(BackgammonEngine.isLegalStateConservation(after))
    }
}
