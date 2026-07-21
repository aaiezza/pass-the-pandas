# Pass the Pandas

A framework-based Kotlin model of the multiplayer dice game Pass the Pandas. It demonstrates injectable chance, semantic transition traces, shared resources, automatic turn yielding, and both first-winner and complete-placement objectives.

## Rules

Standard setup distributes the game's twenty dice according to player count:

| Players | Dice per player |
|---:|---:|
| 2 | 6 |
| 3 | 6 |
| 4 | 5 |
| 5 | 4 |

On a turn, the active player rolls every die she holds:

- `PANDA` dice are distributed among any other active players chosen by the roller.
- `WATER` dice leave the game.
- `BAMBOO` dice enter the shared bamboo forest.
- If no bamboo is rolled, the player takes every die in the forest.
- `BLANK` dice remain with the player.

Under the standard `FIRST_TO_FINISH` objective, the first player to finish a turn with no dice wins. The optional `COMPLETE_PLACEMENTS` variation records finishers, skips them during turn advancement, and continues until the final remaining player receives the last place.

## Players and construction

Callers supply stable `PlayerId` values. `PandaPlayers` records only domain identity and turn order; it does not generate identifiers or retain UI display metadata. A terminal, web application, or persistence adapter may interpret those identifiers or maintain its own profile data.

`StartingDice.Standard` applies the official setup table. Tests and explicit variations can instead use `StartingDice.Fixed(count)`.

## Transition model

A turn without pandas is represented by three semantic transitions. When pandas are rolled, automatic resolution stops at a new authoritative decision state:

```text
PlayerDriven: RollDice
    DiceRolled(faces)
RuleDriven: pass-the-pandas.resolve-roll
    RollResolved(pendingPandas, ...)

Authoritative state: DISTRIBUTE_PANDAS

PlayerDriven: DistributePandas(assignments)
    PandasDistributed(assignments)
RuleDriven: pass-the-pandas.complete-turn
    TurnCompleted(newPlacements, nextPlayer)
```

The player chooses to roll but does not choose its values. The injected `DiceSource` generates those values during the initiating player-driven transition. `DiceRolled` records the realized outcome, so reducers and history replay never invoke randomness again.

Water, bamboo, and blank consequences remain one simultaneous rule-driven transition. Panda distribution is separate because the roller observes the outcome and chooses how to divide those dice. The state retains the pending panda count, turn owner, and decision actor so the game can be persisted and resumed before that choice.

## Deterministic randomness

Production code may use the default random source:

```kotlin
RandomDiceSource()
```

Simulations and tests may inject a seed or a fixed implementation:

```kotlin
RandomDiceSource(seed = 8675309)
DiceSource { count -> List(count) { DieFace.WATER } }
```

Persist and replay the emitted events—not the random source’s internal state—to reproduce completed turns.

## Usage

```kotlin
val (game, initial) = PassThePandas.newGame(
    players = listOf(
        PlayerId("ada"),
        PlayerId("grace"),
        PlayerId("katherine"),
    ),
    diceSource = RandomDiceSource(),
)
val progression = GameEngine(game).playWithTrace(
    initial,
    initial.currentPlayer!!,
    RollDice,
)
val nextState = progression.resultingState

if (nextState.phase == PassThePandasPhase.DISTRIBUTE_PANDAS) {
    val roller = nextState.currentPlayer!!
    val recipient = nextState.registry.activeOpponents(roller, nextState.placements).first()
    val completedTurn = GameEngine(game).play(
        nextState,
        roller,
        DistributePandas(mapOf(recipient to nextState.pendingPandas)),
    )
}
```

## Verification and terminal playtest

```bash
mvn verify
mvn -Pterminal test-compile exec:java
```

The terminal profile runs a seeded computer self-play game and prints every player- and rule-driven transition.
