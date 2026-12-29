package com.sa7eny.app

import kotlin.random.Random

enum class PuzzleKind { MATH, MEMORY, ORDER }

sealed interface Round
data class MathRound(val text: String, val answer: Int) : Round
/** A [size] x [size] grid where [cells] light up. */
data class MemoryRound(val size: Int, val cells: Set<Int>) : Round
data class OrderRound(val numbers: List<Int>, val columns: Int) : Round

data class Puzzle(val kind: PuzzleKind, val level: Int, val rounds: List<Round>)

object Puzzles {
    /** Another kind than last time, so nobody gets used to one. */
    fun pick(last: String, rnd: Random = Random.Default): PuzzleKind =
        PuzzleKind.entries.filter { it.name != last }.random(rnd)

    /** Easy has one round, medium two and hard three. */
    fun make(kind: PuzzleKind, level: Int, rnd: Random = Random.Default) = Puzzle(
        kind, level,
        List(level + 1) {
            when (kind) {
                PuzzleKind.MATH -> math(level, rnd)
                PuzzleKind.MEMORY -> memory(level, rnd)
                PuzzleKind.ORDER -> order(level, rnd)
            }
        },
    )

    private fun math(level: Int, r: Random): MathRound {
        fun of(x: IntRange) = x.random(r)
        return when (level) {
            0 -> { val a = of(3..9); val b = of(3..9); MathRound("$a + $b", a + b) }
            1 -> when (r.nextInt(3)) {
                0 -> { val a = of(14..48); val b = of(13..39); MathRound("$a + $b", a + b) }
                1 -> { val a = of(41..90); val b = of(12..38); MathRound("$a − $b", a - b) }
                else -> { val a = of(4..9); val b = of(4..9); MathRound("$a × $b", a * b) }
            }
            else -> when (r.nextInt(3)) {
                0 -> { val a = of(12..16); val b = of(6..9); val c = of(13..39); MathRound("$a × $b − $c", a * b - c) }
                1 -> { val a = of(12..16); val b = of(6..9); val c = of(17..48); MathRound("$a × $b + $c", a * b + c) }
                else -> { val b = of(3..9); val q = of(6..12); val c = of(17..58); MathRound("${b * q} ÷ $b + $c", q + c) }
            }
        }
    }

    private fun memory(level: Int, r: Random): MemoryRound {
        val size = if (level == 0) 3 else 4
        return MemoryRound(size, (0 until size * size).shuffled(r).take(listOf(3, 5, 6)[level]).toSet())
    }

    private fun order(level: Int, r: Random): OrderRound {
        val (count, max) = listOf(6 to 20, 9 to 60, 12 to 99)[level]
        return OrderRound((1..max).shuffled(r).take(count), 3)
    }
}
