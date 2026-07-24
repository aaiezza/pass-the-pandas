package games.passthepandas

import games.core.GameEngine
import games.core.GameOutcome
import games.core.PlayerId
import games.passthepandas.presentation.ascii.renderAscii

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
        println(state.renderAscii("Initial authoritative state"))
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
            println(progression.renderAscii())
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
