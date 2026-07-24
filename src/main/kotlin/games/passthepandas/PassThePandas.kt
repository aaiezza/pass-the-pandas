package games.passthepandas

import games.core.ConfigurableGameDefinition
import games.core.EventHistory
import games.core.GameConfiguration
import games.core.GameEvent
import games.core.GameOutcome
import games.core.HistoryWritableState
import games.core.InitializedGame
import games.core.LegalIntent
import games.core.PlayerId
import games.core.PlayerIntent
import games.core.PlayerRegistry
import games.core.Resolution
import games.core.ResolutionStep
import games.core.RuleId
import games.core.TurnContext
import games.core.TurnNumber
import kotlin.random.Random

enum class DieFace {
    PANDA,
    WATER,
    BAMBOO,
    BLANK,
}

fun interface DiceSource {
    fun roll(count: Int): List<DieFace>
}

class RandomDiceSource(
    private val random: Random = Random.Default,
    private val faces: List<DieFace> = DieFace.entries,
) : DiceSource {
    init {
        require(faces.isNotEmpty()) { "A die must have at least one face." }
    }

    constructor(seed: Int) : this(Random(seed))

    override fun roll(count: Int): List<DieFace> {
        require(count >= 0) { "Cannot roll a negative number of dice." }
        return List(count) { faces.random(random) }
    }
}

enum class PassThePandasObjective {
    FIRST_TO_FINISH,
    COMPLETE_PLACEMENTS,
}

sealed interface StartingDice {
    fun perPlayer(playerCount: Int): Int

    data object Standard : StartingDice {
        override fun perPlayer(playerCount: Int): Int = when (playerCount) {
            2, 3 -> 6
            4 -> 5
            5 -> 4
            else -> error("Standard Pass the Pandas supports two to five players.")
        }
    }

    data class Fixed(
        val perPlayer: Int,
    ) : StartingDice {
        init {
            require(perPlayer > 0) { "Each player must start with at least one die." }
        }

        override fun perPlayer(playerCount: Int): Int = perPlayer
    }
}

data class PassThePandasConfiguration(
    val startingDice: StartingDice = StartingDice.Standard,
    val objective: PassThePandasObjective = PassThePandasObjective.FIRST_TO_FINISH,
    override val name: String = "Pass the Pandas",
) : GameConfiguration

data class PandaPlayers(
    val turnOrder: List<PlayerId>,
) : PlayerRegistry {
    init {
        require(turnOrder.size in 2..5) { "Pass the Pandas supports two to five players." }
        require(turnOrder.distinct().size == turnOrder.size) { "Player ids must be unique." }
    }

    override val players: Set<PlayerId> = turnOrder.toSet()

    fun activeOpponents(
        of: PlayerId,
        placements: List<PlayerId>,
    ): List<PlayerId> = turnOrder.filter { it != of && it !in placements }

    fun nextActivePlayer(
        after: PlayerId,
        placements: List<PlayerId>,
    ): PlayerId? {
        val start = turnOrder.indexOf(after)
        require(start >= 0) { "Unknown player: $after" }
        return (1..turnOrder.size)
            .asSequence()
            .map { offset -> turnOrder[(start + offset) % turnOrder.size] }
            .firstOrNull { it !in placements }
    }
}

sealed interface PassThePandasIntent : PlayerIntent

data object RollDice : PassThePandasIntent

data class DistributePandas(
    val assignments: Map<PlayerId, Int>,
) : PassThePandasIntent

sealed interface PassThePandasEvent : GameEvent {
    data class DiceRolled(
        val player: PlayerId,
        val faces: List<DieFace>,
    ) : PassThePandasEvent

    data class RollResolved(
        val player: PlayerId,
        val pendingPandas: Int,
        val removedDice: Int,
        val bambooDice: Int,
        val forestDiceTaken: Int,
        val keptDice: Int,
    ) : PassThePandasEvent {
        init {
            require(listOf(pendingPandas, removedDice, bambooDice, forestDiceTaken, keptDice).all { it >= 0 })
        }
    }

    data class PandasDistributed(
        val player: PlayerId,
        val assignments: Map<PlayerId, Int>,
    ) : PassThePandasEvent

    data class Placement(
        val player: PlayerId,
        val place: Int,
    )

    data class TurnCompleted(
        val newPlacements: List<Placement> = emptyList(),
        val nextPlayer: PlayerId,
    ) : PassThePandasEvent

    data class GameCompleted(
        val newPlacements: List<Placement>,
        val winner: PlayerId,
    ) : PassThePandasEvent
}

sealed interface PassThePandasStatus {
    val turn: TurnContext?

    data class AwaitingRoll(
        override val turn: TurnContext,
    ) : PassThePandasStatus

    data class ResolvingRoll(
        val player: PlayerId,
    ) : PassThePandasStatus {
        override val turn = TurnContext.resolving(player)
    }

    data class AwaitingPandaDistribution(
        override val turn: TurnContext,
        val pandas: Int,
    ) : PassThePandasStatus {
        init {
            require(pandas > 0) { "At least one panda must be pending distribution." }
        }
    }

    data class ResolvingPandaDistribution(
        val player: PlayerId,
    ) : PassThePandasStatus {
        override val turn = TurnContext.resolving(player)
    }

    data class Completed(
        val winner: PlayerId,
    ) : PassThePandasStatus {
        override val turn = null
    }
}

data class PassThePandasState(
    val registry: PandaPlayers,
    val diceByPlayer: Map<PlayerId, Int>,
    val bambooForestDice: Int = 0,
    val removedDice: Int = 0,
    val placements: List<PlayerId> = emptyList(),
    val status: PassThePandasStatus,
    override val turnNumber: TurnNumber = TurnNumber(0),
    override val history: EventHistory<PassThePandasEvent> = EventHistory(),
) : HistoryWritableState<PassThePandasEvent> {
    override val turn: TurnContext? get() = status.turn

    init {
        require(diceByPlayer.keys == registry.players) { "Every registered player needs a dice count." }
        require(diceByPlayer.values.all { it >= 0 }) { "Player dice counts cannot be negative." }
        require(bambooForestDice >= 0) { "The bamboo forest dice count cannot be negative." }
        require(removedDice >= 0) { "The removed dice count cannot be negative." }
        require(placements.distinct().size == placements.size) { "A player can receive only one place." }
        require(placements.all { it in registry.players }) { "Only registered players can be placed." }
        when (val status = status) {
            is PassThePandasStatus.AwaitingRoll -> {
                requireActiveTurn(status.turn)
            }

            is PassThePandasStatus.AwaitingPandaDistribution -> {
                requireActiveTurn(status.turn)
            }

            is PassThePandasStatus.ResolvingRoll -> {
                requireActivePlayer(status.player)
            }

            is PassThePandasStatus.ResolvingPandaDistribution -> {
                requireActivePlayer(status.player)
            }

            is PassThePandasStatus.Completed -> {
                require(status.winner in registry.players) { "The winner must be a registered player." }
                require(placements.firstOrNull() == status.winner) { "The winner must hold first place." }
            }
        }
    }

    override fun withHistory(history: EventHistory<PassThePandasEvent>) = copy(history = history)

    fun diceHeldBy(player: PlayerId): Int = diceByPlayer.getValue(player)

    val pendingPandas: Int
        get() = (status as? PassThePandasStatus.AwaitingPandaDistribution)?.pandas ?: 0

    private fun requireActiveTurn(turn: TurnContext) {
        require(turn.owner !in placements) { "A placed player cannot own the turn." }
        require(turn.owner in registry.players) { "The turn owner must be a registered player." }
        require(turn.decisionActors == setOf(turn.owner)) { "Only the turn owner may act." }
    }

    private fun requireActivePlayer(player: PlayerId) {
        require(player in registry.players) { "The resolving player must be registered." }
        require(player !in placements) { "A placed player cannot be resolving a turn." }
    }
}

class PassThePandas(
    override val configuration: PassThePandasConfiguration,
    private val diceSource: DiceSource,
) : ConfigurableGameDefinition<PassThePandasState, PassThePandasIntent, PassThePandasEvent, PassThePandasConfiguration> {
    override fun legalIntents(state: PassThePandasState): Set<LegalIntent<PassThePandasIntent>> = when (state.status) {
        is PassThePandasStatus.AwaitingRoll -> {
            setOf(LegalIntent(RollDice))
        }

        is PassThePandasStatus.AwaitingPandaDistribution -> {
            pandaDistributions(state).mapTo(mutableSetOf(), ::LegalIntent)
        }

        is PassThePandasStatus.ResolvingRoll,
        is PassThePandasStatus.ResolvingPandaDistribution,
        is PassThePandasStatus.Completed,
        -> {
            emptySet()
        }
    }

    override fun resolve(
        state: PassThePandasState,
        actor: PlayerId,
        intent: PassThePandasIntent,
    ): Resolution<PassThePandasEvent> = when (intent) {
        RollDice -> resolveRoll(state, actor)
        is DistributePandas -> resolvePandaDistribution(state, actor, intent)
    }

    private fun resolveRoll(
        state: PassThePandasState,
        actor: PlayerId,
    ): Resolution<PassThePandasEvent> {
        val diceToRoll = state.diceHeldBy(actor)
        val roll = diceSource.roll(diceToRoll)
        require(roll.size == diceToRoll) {
            "DiceSource returned ${roll.size} results for $diceToRoll dice."
        }

        val rolled = PassThePandasEvent.DiceRolled(actor, roll)
        val resolved =
            PassThePandasEvent.RollResolved(
                player = actor,
                pendingPandas = roll.count { it == DieFace.PANDA },
                removedDice = roll.count { it == DieFace.WATER },
                bambooDice = roll.count { it == DieFace.BAMBOO },
                forestDiceTaken = if (DieFace.BAMBOO !in roll) state.bambooForestDice else 0,
                keptDice = roll.count { it == DieFace.BLANK },
            )
        val afterResolution = reduce(reduce(state, rolled), resolved)
        val steps =
            mutableListOf<ResolutionStep<PassThePandasEvent>>(
                ResolutionStep.PlayerDriven(listOf(rolled)),
                ResolutionStep.RuleDriven(RESOLVE_ROLL_RULE, listOf(resolved)),
            )
        if (afterResolution.status is PassThePandasStatus.ResolvingRoll) {
            steps += ResolutionStep.RuleDriven(COMPLETE_TURN_RULE, completionEvents(afterResolution, actor))
        }
        return Resolution(steps)
    }

    private fun resolvePandaDistribution(
        state: PassThePandasState,
        actor: PlayerId,
        intent: DistributePandas,
    ): Resolution<PassThePandasEvent> {
        val distributed = PassThePandasEvent.PandasDistributed(actor, intent.assignments)
        val afterDistribution = reduce(state, distributed)
        return Resolution(
            listOf(
                ResolutionStep.PlayerDriven(listOf(distributed)),
                ResolutionStep.RuleDriven(COMPLETE_TURN_RULE, completionEvents(afterDistribution, actor)),
            ),
        )
    }

    override fun reduce(
        state: PassThePandasState,
        event: PassThePandasEvent,
    ): PassThePandasState = when (event) {
        is PassThePandasEvent.DiceRolled -> {
            state.copy(status = PassThePandasStatus.ResolvingRoll(event.player))
        }

        is PassThePandasEvent.RollResolved -> {
            state.copy(
                diceByPlayer = state.diceByPlayer + (event.player to (event.keptDice + event.forestDiceTaken)),
                bambooForestDice = if (event.forestDiceTaken > 0) 0 else state.bambooForestDice + event.bambooDice,
                removedDice = state.removedDice + event.removedDice,
                status =
                if (event.pendingPandas > 0) {
                    PassThePandasStatus.AwaitingPandaDistribution(TurnContext(event.player), event.pendingPandas)
                } else {
                    PassThePandasStatus.ResolvingRoll(event.player)
                },
            )
        }

        is PassThePandasEvent.PandasDistributed -> {
            state.copy(
                diceByPlayer =
                event.assignments.entries.fold(state.diceByPlayer) { dice, (recipient, count) ->
                    dice + (recipient to (dice.getValue(recipient) + count))
                },
                status = PassThePandasStatus.ResolvingPandaDistribution(event.player),
            )
        }

        is PassThePandasEvent.TurnCompleted -> {
            state.copy(
                placements = state.placements + event.newPlacements.map(PassThePandasEvent.Placement::player),
                status = PassThePandasStatus.AwaitingRoll(TurnContext(event.nextPlayer)),
                turnNumber = TurnNumber(state.turnNumber.value + 1),
            )
        }

        is PassThePandasEvent.GameCompleted -> {
            state.copy(
                placements = state.placements + event.newPlacements.map(PassThePandasEvent.Placement::player),
                status = PassThePandasStatus.Completed(event.winner),
                turnNumber = TurnNumber(state.turnNumber.value + 1),
            )
        }
    }

    override fun outcome(state: PassThePandasState): GameOutcome = when (val status = state.status) {
        is PassThePandasStatus.Completed -> GameOutcome.PlayerWon(status.winner)
        else -> GameOutcome.InProgress
    }

    private fun completionEvents(
        state: PassThePandasState,
        actor: PlayerId,
    ): List<PassThePandasEvent> {
        val placements = state.placements.toMutableList()
        val newPlacements = mutableListOf<PassThePandasEvent.Placement>()
        if (state.diceHeldBy(actor) == 0) {
            placements += actor
            newPlacements += PassThePandasEvent.Placement(actor, placements.size)
        }

        if (configuration.objective == PassThePandasObjective.FIRST_TO_FINISH && placements.isNotEmpty()) {
            return listOf(PassThePandasEvent.GameCompleted(newPlacements, placements.first()))
        }

        val remaining = state.registry.turnOrder.filterNot(placements::contains)
        if (configuration.objective == PassThePandasObjective.COMPLETE_PLACEMENTS && remaining.size == 1) {
            val finalPlayer = remaining.single()
            newPlacements += PassThePandasEvent.Placement(finalPlayer, placements.size + 1)
            return listOf(PassThePandasEvent.GameCompleted(newPlacements, placements.first()))
        }

        val next = requireNotNull(state.registry.nextActivePlayer(actor, placements))
        return listOf(PassThePandasEvent.TurnCompleted(newPlacements, next))
    }

    private fun pandaDistributions(state: PassThePandasState): Set<DistributePandas> {
        val actor = requireNotNull(state.turnOwner)
        val recipients = state.registry.activeOpponents(actor, state.placements)
        require(recipients.isNotEmpty()) { "No active opponents can receive pandas." }
        return allocations(state.pendingPandas, recipients)
            .mapTo(mutableSetOf(), ::DistributePandas)
    }

    private fun allocations(
        total: Int,
        recipients: List<PlayerId>,
    ): Set<Map<PlayerId, Int>> {
        fun generate(
            remaining: Int,
            index: Int,
        ): Set<Map<PlayerId, Int>> {
            if (index == recipients.lastIndex) {
                return setOf(if (remaining == 0) emptyMap() else mapOf(recipients[index] to remaining))
            }
            return (0..remaining).flatMapTo(mutableSetOf()) { count ->
                generate(remaining - count, index + 1).map { allocation ->
                    if (count == 0) allocation else allocation + (recipients[index] to count)
                }
            }
        }
        return generate(total, 0)
    }

    companion object {
        private val RESOLVE_ROLL_RULE = RuleId("pass-the-pandas.resolve-roll")
        private val COMPLETE_TURN_RULE = RuleId("pass-the-pandas.complete-turn")

        fun newGame(
            players: List<PlayerId>,
            diceSource: DiceSource,
            configuration: PassThePandasConfiguration = PassThePandasConfiguration(),
        ): InitializedGame<PassThePandas, PassThePandasState> {
            val registry = PandaPlayers(players)
            val dicePerPlayer = configuration.startingDice.perPlayer(players.size)
            return InitializedGame(
                definition = PassThePandas(configuration, diceSource),
                initialState =
                PassThePandasState(
                    registry = registry,
                    diceByPlayer = players.associateWith { dicePerPlayer },
                    status = PassThePandasStatus.AwaitingRoll(TurnContext(players.first())),
                ),
            )
        }
    }
}
