package games.passthepandas

import games.core.GameEngine
import games.core.GameOutcome
import games.core.IllegalIntentException
import games.core.PlayerId
import games.core.TurnContext
import games.passthepandas.presentation.ascii.renderAscii
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PassThePandasEdgeCaseTest {
    private val ada = PlayerId("ada")
    private val grace = PlayerId("grace")
    private val katherine = PlayerId("katherine")

    @Test
    fun `passing an all-panda roll completes the roller with no dice`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace),
                DiceSource { count -> List(count) { DieFace.PANDA } },
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(2)),
            )
        val engine = GameEngine(game)
        val awaitingDistribution = engine.play(initial, ada, RollDice)

        val completed =
            engine.play(
                awaitingDistribution,
                ada,
                DistributePandas(mapOf(grace to 2)),
            )

        assertEquals(
            GameOutcome.PlayerWon(ada),
            game.outcome(completed),
            completed.renderAscii(),
        )
        assertEquals(listOf(ada), completed.placements)
        assertEquals(0, completed.diceHeldBy(ada))
        assertEquals(4, completed.diceHeldBy(grace))
        assertEquals(initial.totalDice(), completed.totalDice())
    }

    @Test
    fun `a player who already placed cannot receive pandas`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace, katherine),
                DiceSource { count -> List(count) { DieFace.PANDA } },
                PassThePandasConfiguration(
                    startingDice = StartingDice.Fixed(2),
                    objective = PassThePandasObjective.COMPLETE_PLACEMENTS,
                ),
            )
        val scenario =
            initial.copy(
                diceByPlayer = initial.diceByPlayer + (grace to 0),
                placements = listOf(grace),
                status = PassThePandasStatus.AwaitingPandaDistribution(TurnContext(ada), pandas = 2),
            )

        val distributions = game.legalIntents(scenario).map { it.intent as DistributePandas }

        assertEquals(setOf(DistributePandas(mapOf(katherine to 2))), distributions.toSet())
        assertTrue(distributions.all { grace !in it.assignments })
    }

    @Test
    fun `unknown negative and explicit zero panda allocations are rejected`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace, katherine),
                DiceSource { count -> List(count) { DieFace.PANDA } },
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(2)),
            )
        val engine = GameEngine(game)
        val awaitingDistribution = engine.play(initial, ada, RollDice)
        val unknown = PlayerId("unknown")
        val invalid =
            listOf(
                DistributePandas(mapOf(unknown to 2)),
                DistributePandas(mapOf(grace to -1, katherine to 3)),
                DistributePandas(mapOf(grace to 2, katherine to 0)),
            )

        invalid.forEach { distribution ->
            assertThrows(IllegalIntentException::class.java) {
                engine.play(awaitingDistribution, ada, distribution)
            }
        }

        assertFalse(invalid.any { candidate -> game.legalIntents(awaitingDistribution).any { it.intent == candidate } })
    }

    private fun PassThePandasState.totalDice(): Int = diceByPlayer.values.sum() + bambooForestDice + removedDice + pendingPandas
}
