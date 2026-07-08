package io.github.aaiezza.passthepandas

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PassThePandasGameTest {
    @Test
    fun `pandas pass to the next player and water leaves the game`() {
        val game = PassThePandasGame(
            playerNames = listOf("Ada", "Grace"),
            dicePerPlayer = 5,
            diceRoller = FixedDiceRoller(
                listOf(
                    DieFace.PANDA,
                    DieFace.PANDA,
                    DieFace.WATER,
                    DieFace.BAMBOO,
                    DieFace.BLANK,
                ),
            ),
        )

        val turn = game.takeTurn()

        assertEquals(PlayerId(0), turn.player)
        assertEquals(TurnEffect(passedDice = 2, removedDice = 1, keptDice = 2), turn.effect)
        assertEquals(2, turn.state.players[0].dice)
        assertEquals(7, turn.state.players[1].dice)
        assertEquals(1, turn.state.currentPlayerIndex)
        assertEquals(GameStatus.InProgress, turn.state.status)
    }

    @Test
    fun `a player wins as soon as they have no dice after their turn`() {
        val game = PassThePandasGame(
            playerNames = listOf("Ada", "Grace"),
            dicePerPlayer = 2,
            diceRoller = FixedDiceRoller(listOf(DieFace.WATER, DieFace.WATER)),
        )

        val turn = game.takeTurn()

        assertEquals(0, turn.state.players[0].dice)
        assertEquals(GameStatus.Won(PlayerId(0)), turn.state.status)
    }

    @Test
    fun `the game requires at least two players`() {
        assertFailsWith<IllegalArgumentException> {
            PassThePandasGame(playerNames = listOf("Solo"))
        }
    }
}

private class FixedDiceRoller(
    private val roll: List<DieFace>,
) : DiceRoller {
    override fun roll(count: Int): List<DieFace> {
        assertEquals(count, roll.size)
        return roll
    }
}
