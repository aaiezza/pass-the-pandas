package games.passthepandas

import games.core.EventHistory
import games.core.GameEngine
import games.core.GameOutcome
import games.core.PlayerId
import games.core.RuleId
import games.core.TransitionCause
import games.core.TurnContext
import games.passthepandas.presentation.ascii.renderAscii
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PassThePandasIntegrationTest {
    private val ada = PlayerId("ada")
    private val grace = PlayerId("grace")
    private val katherine = PlayerId("katherine")
    private val dorothy = PlayerId("dorothy")

    @Test
    fun `a panda roll pauses until the player distributes every panda`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace),
                FixedDiceSource(
                    DieFace.PANDA,
                    DieFace.PANDA,
                    DieFace.WATER,
                    DieFace.BAMBOO,
                    DieFace.BLANK,
                ),
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(5)),
            )
        val actor = initial.requireDecisionActor()

        val engine = GameEngine(game)

        val rollProgression = engine.playWithTrace(initial, actor, RollDice)

        assertEquals(
            listOf(
                TransitionCause.PlayerDriven(actor, RollDice),
                TransitionCause.RuleDriven(RuleId("pass-the-pandas.resolve-roll")),
            ),
            rollProgression.steps.map { it.cause },
        )
        val awaitingDistribution = rollProgression.resultingState
        val distributionStatus =
            assertInstanceOf(
                PassThePandasStatus.AwaitingPandaDistribution::class.java,
                awaitingDistribution.status,
            )
        assertEquals(2, distributionStatus.pandas)
        assertEquals(2, awaitingDistribution.pendingPandas)
        assertEquals(actor, awaitingDistribution.turnOwner)
        assertEquals(setOf(actor), awaitingDistribution.decisionActors)
        assertEquals(1, awaitingDistribution.diceHeldBy(actor))
        assertEquals(5, awaitingDistribution.diceHeldBy(grace))
        assertEquals(1, awaitingDistribution.bambooForestDice)
        assertEquals(1, awaitingDistribution.removedDice)
        val rolled =
            assertInstanceOf(
                PassThePandasEvent.DiceRolled::class.java,
                rollProgression.steps
                    .first()
                    .events
                    .single(),
            )
        assertEquals(
            listOf(DieFace.PANDA, DieFace.PANDA, DieFace.WATER, DieFace.BAMBOO, DieFace.BLANK),
            rolled.faces,
        )
        assertTrue(
            rollProgression.steps
                .first()
                .resultingState.status is PassThePandasStatus.ResolvingRoll,
        )
        assertTrue(
            rollProgression.steps
                .first()
                .resultingState.decisionActors
                .isEmpty(),
        )
        assertEquals(
            actor,
            rollProgression.steps
                .first()
                .resultingState.turnOwner,
        )

        val distribution = DistributePandas(mapOf(grace to 2))
        val distributionProgression = engine.playWithTrace(awaitingDistribution, actor, distribution)

        assertEquals(
            listOf(
                TransitionCause.PlayerDriven(actor, distribution),
                TransitionCause.RuleDriven(RuleId("pass-the-pandas.complete-turn")),
            ),
            distributionProgression.steps.map { it.cause },
        )
        assertEquals(7, distributionProgression.resultingState.diceHeldBy(grace))
        assertEquals(grace, distributionProgression.resultingState.turnOwner)
        assertEquals(4, distributionProgression.resultingState.history.transitions.size)
        assertTrue(
            distributionProgression.steps
                .first()
                .resultingState.status is
                PassThePandasStatus.ResolvingPandaDistribution,
        )
        assertTrue(
            distributionProgression.steps
                .first()
                .resultingState.decisionActors
                .isEmpty(),
        )
        assertEquals(
            actor,
            distributionProgression.steps
                .first()
                .resultingState.turnOwner,
        )
    }

    @Test
    fun `pandas may be divided among multiple active opponents`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace, katherine),
                FixedDiceSource(DieFace.PANDA, DieFace.PANDA),
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(2)),
            )
        val engine = GameEngine(game)
        val actor = initial.requireDecisionActor()
        val awaitingDistribution = engine.play(initial, actor, RollDice)
        val distribution =
            DistributePandas(
                mapOf(
                    grace to 1,
                    katherine to 1,
                ),
            )

        assertTrue(game.legalIntents(awaitingDistribution).any { it.intent == distribution })

        val completed = engine.play(awaitingDistribution, actor, distribution)

        assertEquals(3, completed.diceHeldBy(grace))
        assertEquals(3, completed.diceHeldBy(katherine))
        assertEquals(0, completed.pendingPandas)
    }

    @Test
    fun `terminal trace identifies every panda recipient`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace, katherine),
                FixedDiceSource(DieFace.PANDA, DieFace.PANDA),
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(2)),
            )
        val engine = GameEngine(game)
        val actor = initial.requireDecisionActor()
        val awaitingDistribution = engine.play(initial, actor, RollDice)
        val progression =
            engine.playWithTrace(
                awaitingDistribution,
                actor,
                DistributePandas(
                    mapOf(
                        grace to 1,
                        katherine to 1,
                    ),
                ),
            )

        val rendered = progression.renderAscii()

        assertTrue(rendered.contains("Passed 2 (grace→1, katherine→1)"))
    }

    @Test
    fun `panda distribution rejects the roller and incomplete assignments`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace, katherine),
                FixedDiceSource(DieFace.PANDA, DieFace.PANDA),
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(2)),
            )
        val engine = GameEngine(game)
        val actor = initial.requireDecisionActor()
        val awaitingDistribution = engine.play(initial, actor, RollDice)

        assertThrows(IllegalArgumentException::class.java) {
            engine.play(awaitingDistribution, actor, DistributePandas(mapOf(actor to 2)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            engine.play(awaitingDistribution, actor, DistributePandas(mapOf(grace to 1)))
        }
    }

    @Test
    fun `bamboo remains in the forest until a player rolls no bamboo and takes it`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace),
                SequenceDiceSource(
                    listOf(DieFace.BAMBOO, DieFace.BLANK),
                    listOf(DieFace.BLANK, DieFace.BLANK),
                ),
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(2)),
            )
        val engine = GameEngine(game)

        val afterAda = engine.play(initial, initial.requireDecisionActor(), RollDice)
        val afterGrace = engine.play(afterAda, afterAda.requireDecisionActor(), RollDice)

        assertEquals(1, afterAda.bambooForestDice)
        assertEquals(1, afterAda.diceHeldBy(ada))
        assertEquals(0, afterGrace.bambooForestDice)
        assertEquals(3, afterGrace.diceHeldBy(grace))
        assertEquals(initial.totalDice(), afterGrace.totalDice())
    }

    @Test
    fun `first winner objective ends when the active player has no dice`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace),
                FixedDiceSource(DieFace.WATER, DieFace.WATER),
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(2)),
            )
        val actor = initial.requireDecisionActor()

        val progression = GameEngine(game).playWithTrace(initial, actor, RollDice)
        val result = progression.resultingState

        assertEquals(listOf(actor), result.placements)
        assertEquals(PassThePandasStatus.Completed(actor), result.status)
        assertEquals(GameOutcome.PlayerWon(actor), game.outcome(result))
        assertEquals(null, result.turn)
        assertEquals(1, result.turnNumber.value)
        assertEquals(initial.totalDice(), result.totalDice())
        assertTrue(
            progression.steps
                .last()
                .events
                .single() is PassThePandasEvent.GameCompleted,
        )
    }

    @Test
    fun `a roll without pandas remains rule driven until the next player may roll`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace),
                FixedDiceSource(DieFace.BLANK),
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(1)),
            )

        val progression = GameEngine(game).playWithTrace(initial, ada, RollDice)

        assertEquals(3, progression.steps.size)
        assertTrue(progression.steps[0].resultingState.status is PassThePandasStatus.ResolvingRoll)
        assertTrue(progression.steps[1].resultingState.status is PassThePandasStatus.ResolvingRoll)
        assertEquals(
            PassThePandasStatus.AwaitingRoll(TurnContext(grace)),
            progression.resultingState.status,
        )
        assertTrue(progression.steps.take(2).all { it.resultingState.decisionActors.isEmpty() })
        assertTrue(progression.steps.take(2).all { it.resultingState.turnOwner == ada })
    }

    @Test
    fun `lifecycle statuses reject contradictory player and completion data`() {
        val registry = PandaPlayers(listOf(ada, grace))
        val dice = mapOf(ada to 1, grace to 1)

        assertThrows(IllegalArgumentException::class.java) {
            PassThePandasState(
                registry = registry,
                diceByPlayer = dice,
                placements = listOf(ada),
                status = PassThePandasStatus.AwaitingRoll(TurnContext(ada)),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PassThePandasStatus.AwaitingPandaDistribution(TurnContext(ada), pandas = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PassThePandasState(
                registry = registry,
                diceByPlayer = dice,
                placements = listOf(ada),
                status = PassThePandasStatus.Completed(grace),
            )
        }
    }

    @Test
    fun `places objective records finishers skips them and assigns the final place`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace, katherine),
                SequenceDiceSource(
                    listOf(DieFace.WATER),
                    listOf(DieFace.WATER),
                ),
                PassThePandasConfiguration(
                    startingDice = StartingDice.Fixed(1),
                    objective = PassThePandasObjective.COMPLETE_PLACEMENTS,
                ),
            )
        val engine = GameEngine(game)

        val afterAda = engine.play(initial, initial.requireDecisionActor(), RollDice)
        val completed = engine.play(afterAda, afterAda.requireDecisionActor(), RollDice)

        assertEquals(listOf(ada), afterAda.placements)
        assertEquals(grace, afterAda.turnOwner)
        assertEquals(
            listOf(ada, grace, katherine),
            completed.placements,
        )
        assertEquals(GameOutcome.PlayerWon(ada), game.outcome(completed))
        assertEquals(PassThePandasStatus.Completed(ada), completed.status)
        assertEquals(null, completed.turn)
    }

    @Test
    fun `turn advancement skips a player who already placed`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace, katherine, dorothy),
                SequenceDiceSource(
                    listOf(DieFace.WATER),
                    listOf(DieFace.BLANK),
                    listOf(DieFace.BLANK),
                    listOf(DieFace.BLANK),
                ),
                PassThePandasConfiguration(
                    startingDice = StartingDice.Fixed(1),
                    objective = PassThePandasObjective.COMPLETE_PLACEMENTS,
                ),
            )
        val engine = GameEngine(game)

        val afterAda = engine.play(initial, initial.requireDecisionActor(), RollDice)
        val afterGrace = engine.play(afterAda, afterAda.requireDecisionActor(), RollDice)
        val afterKatherine = engine.play(afterGrace, afterGrace.requireDecisionActor(), RollDice)
        val afterDorothy = engine.play(afterKatherine, afterKatherine.requireDecisionActor(), RollDice)

        assertEquals(listOf(ada), afterDorothy.placements)
        assertEquals(grace, afterDorothy.turnOwner)
    }

    @Test
    fun `history replays to the same domain state without consulting the dice source`() {
        val source = FixedDiceSource(DieFace.PANDA, DieFace.WATER, DieFace.BAMBOO, DieFace.BLANK)
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace),
                source,
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(4)),
            )

        val engine = GameEngine(game)
        val afterRoll = engine.play(initial, initial.requireDecisionActor(), RollDice)
        val result =
            engine.play(
                afterRoll,
                afterRoll.requireDecisionActor(),
                DistributePandas(mapOf(grace to 1)),
            )
        val replayed = result.history.states(initial, game::reduce).last()

        assertEquals(1, source.rollCount)
        assertEquals(result.copy(history = EventHistory()), replayed)
        assertEquals(1, source.rollCount)
    }

    @Test
    fun `equal seeds produce equal roll sequences`() {
        val first = RandomDiceSource(seed = 8675309)
        val second = RandomDiceSource(seed = 8675309)

        assertEquals(first.roll(20), second.roll(20))
    }

    @Test
    fun `standard setup derives starting dice from the supplied player count`() {
        mapOf(2 to 6, 3 to 6, 4 to 5, 5 to 4).forEach { (playerCount, expectedDice) ->
            val players = (1..playerCount).map { PlayerId("standard-$playerCount-$it") }

            val (_, state) = PassThePandas.newGame(players, DiceSource { emptyList() })

            assertEquals(players, state.registry.turnOrder)
            assertTrue(players.all { state.diceHeldBy(it) == expectedDice })
        }
    }

    @Test
    fun `standard game supports two to five caller supplied players`() {
        assertThrows(IllegalArgumentException::class.java) {
            PassThePandas.newGame(listOf(ada), DiceSource { emptyList() })
        }
        assertThrows(IllegalArgumentException::class.java) {
            PassThePandas.newGame((1..6).map { PlayerId("player-$it") }, DiceSource { emptyList() })
        }
    }

    @Test
    fun `a dice source must return exactly the requested number of faces`() {
        val (game, initial) =
            PassThePandas.newGame(
                listOf(ada, grace),
                DiceSource { emptyList() },
                PassThePandasConfiguration(startingDice = StartingDice.Fixed(1)),
            )

        val error =
            assertThrows(IllegalArgumentException::class.java) {
                GameEngine(game).play(initial, initial.requireDecisionActor(), RollDice)
            }

        assertTrue(error.message.orEmpty().contains("returned 0 results for 1 dice"))
    }
}

private fun PassThePandasState.totalDice(): Int = diceByPlayer.values.sum() + bambooForestDice + removedDice + pendingPandas

private fun PassThePandasState.requireDecisionActor(): PlayerId = requireNotNull(currentPlayer) { "Expected exactly one player decision actor." }

private class FixedDiceSource(
    vararg roll: DieFace,
) : DiceSource {
    private val result = roll.toList()
    var rollCount: Int = 0
        private set

    override fun roll(count: Int): List<DieFace> {
        rollCount++
        return result
    }
}

private class SequenceDiceSource(
    vararg rolls: List<DieFace>,
) : DiceSource {
    private val results = rolls.toList()
    private var next = 0

    override fun roll(count: Int): List<DieFace> = results[next++]
}
