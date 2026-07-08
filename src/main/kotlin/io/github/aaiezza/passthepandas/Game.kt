package io.github.aaiezza.passthepandas

class PassThePandasGame(
    playerNames: List<String>,
    private val diceRoller: DiceRoller = RandomDiceRoller(),
    dicePerPlayer: Int = 5,
) {
    init {
        require(playerNames.size >= 2) { "Pass the Pandas needs at least two players." }
        require(dicePerPlayer > 0) { "Each player must start with at least one die." }
    }

    var state: GameState = GameState.newGame(playerNames, dicePerPlayer)
        private set

    fun takeTurn(): TurnResult {
        check(state.status == GameStatus.InProgress) { "The game is already over." }

        val player = state.currentPlayer
        if (player.dice == 0) {
            state = state.withWinner(player.id)
            return TurnResult(player.id, emptyList(), TurnEffect(), state)
        }

        val roll = diceRoller.roll(player.dice)
        require(roll.size == player.dice) {
            "DiceRoller returned ${roll.size} results for ${player.dice} dice."
        }

        val effect = TurnEffect.from(roll)
        val forestDiceTaken = if (effect.bambooDice == 0) state.bambooForestDice else 0
        val nextBambooForestDice = if (effect.bambooDice == 0) {
            0
        } else {
            state.bambooForestDice + effect.bambooDice
        }
        val diceAfterTurn = state.players.map { current ->
            when (current.id) {
                player.id -> current.copy(
                    dice = current.dice -
                        effect.passedDice -
                        effect.removedDice -
                        effect.bambooDice +
                        forestDiceTaken,
                )
                state.nextPlayer.id -> current.copy(dice = current.dice + effect.passedDice)
                else -> current
            }
        }
        val updatedEffect = effect.copy(forestDiceTaken = forestDiceTaken)

        val winner = diceAfterTurn.firstOrNull { it.id == player.id && it.dice == 0 }?.id
        state = if (winner != null) {
            state.copy(
                players = diceAfterTurn,
                bambooForestDice = nextBambooForestDice,
                status = GameStatus.Won(winner),
            )
        } else {
            state.copy(
                players = diceAfterTurn,
                bambooForestDice = nextBambooForestDice,
                currentPlayerIndex = state.nextPlayerIndex(),
            )
        }

        return TurnResult(player.id, roll, updatedEffect, state)
    }
}

data class GameState(
    val players: List<PlayerState>,
    val currentPlayerIndex: Int,
    val status: GameStatus,
    val bambooForestDice: Int = 0,
) {
    init {
        require(players.size >= 2) { "Game state needs at least two players." }
        require(currentPlayerIndex in players.indices) { "Current player index is out of range." }
        require(bambooForestDice >= 0) { "Bamboo forest dice cannot be negative." }
    }

    val currentPlayer: PlayerState
        get() = players[currentPlayerIndex]

    val nextPlayer: PlayerState
        get() = players[nextPlayerIndex()]

    fun nextPlayerIndex(): Int = (currentPlayerIndex + 1) % players.size

    fun withWinner(playerId: PlayerId): GameState = copy(status = GameStatus.Won(playerId))

    companion object {
        fun newGame(playerNames: List<String>, dicePerPlayer: Int): GameState =
            GameState(
                players = playerNames.mapIndexed { index, name ->
                    PlayerState(PlayerId(index), name, dicePerPlayer)
                },
                currentPlayerIndex = 0,
                status = GameStatus.InProgress,
            )
    }
}

data class PlayerId(val value: Int)

data class PlayerState(
    val id: PlayerId,
    val name: String,
    val dice: Int,
)

sealed interface GameStatus {
    data object InProgress : GameStatus

    data class Won(val winner: PlayerId) : GameStatus
}

data class TurnResult(
    val player: PlayerId,
    val roll: List<DieFace>,
    val effect: TurnEffect,
    val state: GameState,
)

data class TurnEffect(
    val passedDice: Int = 0,
    val removedDice: Int = 0,
    val bambooDice: Int = 0,
    val forestDiceTaken: Int = 0,
    val keptDice: Int = 0,
) {
    companion object {
        fun from(roll: List<DieFace>): TurnEffect =
            TurnEffect(
                passedDice = roll.count { it == DieFace.PANDA },
                removedDice = roll.count { it == DieFace.WATER },
                bambooDice = roll.count { it == DieFace.BAMBOO },
                keptDice = roll.count { it == DieFace.BLANK },
            )
    }
}
