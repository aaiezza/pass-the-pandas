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
        assertEquals(TurnEffect(passedDice = 2, removedDice = 1, bambooDice = 1, keptDice = 1), turn.effect)
        assertEquals(1, turn.state.players[0].dice)
        assertEquals(7, turn.state.players[1].dice)
        assertEquals(1, turn.state.bambooForestDice)
        assertEquals(1, turn.state.currentPlayerIndex)
        assertEquals(GameStatus.InProgress, turn.state.status)
    }

    @Test
    fun `bamboo joins the forest until a player rolls no bamboo and takes it`() {
        val game = PassThePandasGame(
            playerNames = listOf("Ada", "Grace"),
            dicePerPlayer = 2,
            diceRoller = SequenceDiceRoller(
                listOf(DieFace.BAMBOO, DieFace.BLANK),
                listOf(DieFace.BLANK, DieFace.BLANK),
            ),
        )

        val firstTurn = game.takeTurn()
        val secondTurn = game.takeTurn()

        assertEquals(1, firstTurn.state.players[0].dice)
        assertEquals(1, firstTurn.state.bambooForestDice)
        assertEquals(TurnEffect(bambooDice = 1, keptDice = 1), firstTurn.effect)

        assertEquals(3, secondTurn.state.players[1].dice)
        assertEquals(0, secondTurn.state.bambooForestDice)
        assertEquals(TurnEffect(forestDiceTaken = 1, keptDice = 2), secondTurn.effect)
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
        assertEquals(listOf(PlayerId(0)), turn.state.placements)
    }

    @Test
    fun `places mode keeps assigning places after the first player finishes`() {
        val game = PassThePandasGame(
            playerNames = listOf("Ada", "Grace", "Katherine"),
            dicePerPlayer = 1,
            objective = GameObjective.Places,
            diceRoller = SequenceDiceRoller(
                listOf(DieFace.WATER),
                listOf(DieFace.WATER),
            ),
        )

        val firstTurn = game.takeTurn()
        val secondTurn = game.takeTurn()

        assertEquals(GameStatus.InProgress, firstTurn.state.status)
        assertEquals(listOf(PlayerId(0)), firstTurn.state.placements)
        assertEquals(PlayerId(1), firstTurn.state.currentPlayer.id)

        assertEquals(GameStatus.PlacesAssigned, secondTurn.state.status)
        assertEquals(listOf(PlayerId(0), PlayerId(1), PlayerId(2)), secondTurn.state.placements)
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

private class SequenceDiceRoller(
    private vararg val rolls: List<DieFace>,
) : DiceRoller {
    private var nextRoll = 0

    override fun roll(count: Int): List<DieFace> {
        val roll = rolls[nextRoll++]
        assertEquals(count, roll.size)
        return roll
    }
}
