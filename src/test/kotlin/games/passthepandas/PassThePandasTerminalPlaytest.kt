package games.passthepandas

import games.core.GameEngine
import games.core.GameOutcome
import games.core.PlayerId
import games.core.Progression
import games.core.TransitionCause

object PassThePandasTerminalPlaytest {
    @JvmStatic
    fun main(args: Array<String>) {
        val (game, initial) =
            PassThePandas.newGame(
                players = listOf(PlayerId("Ada"), PlayerId("Grace"), PlayerId("Katherine")),
                diceSource = RandomDiceSource(seed = 8675309),
                configuration = PassThePandasConfiguration(objective = PassThePandasObjective.COMPLETE_PLACEMENTS),
            )
        val engine = GameEngine(game)
        var state = initial

        println("Pass the Pandas: seeded computer self-play transition trace")
        println(PassThePandasTerminalRenderer.render(state))
        while (game.outcome(state) == GameOutcome.InProgress) {
            val actor = requireNotNull(state.currentPlayer)
            val intent =
                when (state.status) {
                    is PassThePandasStatus.AwaitingRoll -> RollDice

                    is PassThePandasStatus.AwaitingPandaDistribution -> choosePandaDistribution(state, actor)

                    is PassThePandasStatus.ResolvingRoll,
                    is PassThePandasStatus.ResolvingPandaDistribution,
                    is PassThePandasStatus.Completed,
                    -> error("The terminal received a state that does not await player intent: ${state.status}")
                }
            val progression = engine.playWithTrace(state, actor, intent)
            print(PassThePandasTerminalRenderer.render(progression))
            state = progression.resultingState
        }

        println("Final places: ${state.placements.mapIndexed { index, player -> "${index + 1}. ${player.value}" }.joinToString()}")
    }

    private fun choosePandaDistribution(
        state: PassThePandasState,
        actor: PlayerId,
    ): DistributePandas {
        val opponents = state.registry.activeOpponents(actor, state.placements)
        val assignments = linkedMapOf<PlayerId, Int>()
        repeat(state.pendingPandas) { index ->
            val recipient = opponents[index % opponents.size]
            assignments[recipient] = assignments.getOrDefault(recipient, 0) + 1
        }
        return DistributePandas(assignments)
    }
}

internal object PassThePandasTerminalRenderer {
    fun render(progression: Progression<PassThePandasState, PassThePandasEvent>): String = buildString {
        progression.steps.forEach { step ->
            appendLine()
            appendLine(
                when (val cause = step.cause) {
                    is TransitionCause.PlayerDriven -> {
                        when (cause.intent) {
                            RollDice -> "Player-driven: ${cause.actor.value} rolls"
                            is DistributePandas -> "Player-driven: ${cause.actor.value} distributes pandas"
                            else -> error("Unsupported intent: ${cause.intent}")
                        }
                    }

                    is TransitionCause.RuleDriven -> {
                        "Rule-driven: ${cause.rule.value}"
                    }
                },
            )
            step.events.forEach { appendLine("  ${describe(it, step.resultingState)}") }
            append(render(step.resultingState))
        }
    }

    private fun describe(
        event: PassThePandasEvent,
        state: PassThePandasState,
    ): String = when (event) {
        is PassThePandasEvent.DiceRolled -> {
            event.faces.joinToString(prefix = "Rolled: ")
        }

        is PassThePandasEvent.RollResolved -> {
            buildString {
                append("Removed ${event.removedDice}, forest +${event.bambooDice}/-${event.forestDiceTaken}, kept ${event.keptDice}")
                if (event.pendingPandas > 0) append("; awaiting distribution of ${event.pendingPandas} panda(s)")
            }
        }

        is PassThePandasEvent.PandasDistributed -> {
            val assignments =
                state.registry.turnOrder
                    .filter(event.assignments::containsKey)
                    .joinToString { player -> "${player.value}→${event.assignments.getValue(player)}" }
            "Passed ${event.assignments.values.sum()} ($assignments)"
        }

        is PassThePandasEvent.TurnCompleted -> {
            buildString {
                event.newPlacements.forEach { placement ->
                    append("${placement.player.value} takes place ${placement.place}. ")
                }
                append("Turn passes to ${event.nextPlayer.value}")
            }
        }

        is PassThePandasEvent.GameCompleted -> {
            buildString {
                event.newPlacements.forEach { placement ->
                    append("${placement.player.value} takes place ${placement.place}. ")
                }
                append("Game complete; ${event.winner.value} wins")
            }
        }
    }

    fun render(state: PassThePandasState): String = buildString {
        appendLine("  Status: ${describeStatus(state.status)}")
        appendLine("  Dice: ${state.registry.turnOrder.joinToString { "${it.value}=${state.diceHeldBy(it)}" }}")
        appendLine("  Bamboo forest: ${state.bambooForestDice}; removed: ${state.removedDice}")
        if (state.pendingPandas > 0) appendLine("  Pending panda distribution: ${state.pendingPandas}")
        if (state.placements.isNotEmpty()) {
            appendLine("  Places: ${state.placements.joinToString { it.value }}")
        }
        append("  Turn owner: ${state.turnOwner?.value ?: "none"}; decision actors: ")
        append("${state.decisionActors.joinToString { it.value }.ifEmpty { "none" }}\n")
    }

    private fun describeStatus(status: PassThePandasStatus): String = when (status) {
        is PassThePandasStatus.AwaitingRoll -> {
            "awaiting roll"
        }

        is PassThePandasStatus.ResolvingRoll -> {
            "resolving ${status.player.value}'s roll"
        }

        is PassThePandasStatus.AwaitingPandaDistribution -> {
            "awaiting ${status.turn.owner.value}'s distribution of ${status.pandas} panda(s)"
        }

        is PassThePandasStatus.ResolvingPandaDistribution -> {
            "resolving ${status.player.value}'s panda distribution"
        }

        is PassThePandasStatus.Completed -> {
            "complete; ${status.winner.value} won"
        }
    }
}
