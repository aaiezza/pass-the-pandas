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

Authoritative state: AwaitingPandaDistribution

PlayerDriven: DistributePandas(assignments)
    PandasDistributed(assignments)
RuleDriven: pass-the-pandas.complete-turn
    TurnCompleted(newPlacements, nextPlayer)
```

The player chooses to roll but does not choose its values. The injected `DiceSource` generates those values during the initiating player-driven transition. `DiceRolled` records the realized outcome, so reducers and history replay never invoke randomness again.

The complete roll belongs to that event and its transition trace rather than being duplicated in authoritative state. Rules consume the event's derived `RollResolved` consequences immediately. If pandas require another decision, the settled state retains only the positive pending-panda count needed to resume legal play. Clients that want to display or animate the roll read `DiceRolled` from the returned progression or history.

Water, bamboo, and blank consequences remain one simultaneous rule-driven transition. Panda distribution is separate because the roller observes the outcome and chooses how to divide those dice. The state retains the pending panda count, turn owner, and decision actor so the game can be persisted and resumed before that choice.

## Lifecycle model

`PassThePandasState.status` exhaustively describes what the game is waiting for:

| Status | Decision actor | Meaning |
|---|---|---|
| `AwaitingRoll` | Turn owner | The authoritative state at the start of an active player's turn. |
| `ResolvingRoll` | None | A trace state while the current owner's recorded dice outcome and automatic roll rules resolve. |
| `AwaitingPandaDistribution` | Turn owner | An authoritative state containing the positive number of pandas the roller must assign. |
| `ResolvingPandaDistribution` | None | A trace state after the current owner's assignment while placement and turn-completion rules resolve. |
| `Completed` | None | The game is terminal and records the first-place winner. |

The pending panda count belongs only to `AwaitingPandaDistribution`; it cannot contradict a separate phase or nullable turn. `TurnCompleted` always names a real next player, while terminal progression emits `GameCompleted`.

Resolving statuses retain the turn owner for history and explanation while exposing no decision actors. The owner does not yield merely because deterministic rules are running.

The statuses remain flat rather than nesting panda distribution beneath roll resolution. Both descriptions are conceptually accurate, but the flat model is currently more direct and exhaustive. Nested phases should be introduced only if later rules or variants need independent ordering, resumption, or extension within roll resolution.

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

## ASCII presentation

ASCII rendering is an opt-in presentation adapter rather than behavior on the core state:

```kotlin
import games.passthepandas.presentation.ascii.renderAscii

println(state.renderAscii())
```

The renderer presents player dice pools, placements, the bamboo forest, removed dice, pending pandas, turn ownership, and decision actors as deterministic component tables. Annotations target real component identities: a particular player's dice pool or one of the shared resource pools. The authoritative model currently tracks conserved dice counts rather than individual die identities, so the presentation layer deliberately does not invent `DieId` values. Annotations remain outside authoritative state, history, legality, and replay.

Roll events use compact semantic symbols—`🐼` for panda, `💧` for water, `🌱` for bamboo, and `◻️` for blank. They appear only in descriptive trace text, not fixed-width table cells, so terminal-dependent emoji widths cannot distort the component layout.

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
    requireNotNull(initial.currentPlayer),
    RollDice,
)
val nextState = progression.resultingState

if (nextState.status is PassThePandasStatus.AwaitingPandaDistribution) {
    val roller = requireNotNull(nextState.currentPlayer)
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
mvn spotless:apply
mvn verify
mvn -Pterminal test-compile exec:java
```

The terminal profile runs a seeded computer self-play game and prints every player- and rule-driven transition.
