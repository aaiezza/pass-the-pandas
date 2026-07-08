package io.github.aaiezza.passthepandas

import kotlin.random.Random

/**
 * Supplies die rolls to the game engine.
 */
fun interface DiceRoller {
    fun roll(count: Int): List<DieFace>
}

class RandomDiceRoller(
    private val random: Random = Random.Default,
    private val faces: List<DieFace> = DieFace.entries,
) : DiceRoller {
    init {
        require(faces.isNotEmpty()) { "A die must have at least one face." }
    }

    override fun roll(count: Int): List<DieFace> {
        require(count >= 0) { "Cannot roll a negative number of dice." }

        return List(count) { faces.random(random) }
    }
}
