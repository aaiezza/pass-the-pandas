# Pass the Pandas

A Kotlin library for modeling and simulating the dice game Pass the Pandas.

This repository is starting with the game engine only. Bot players can build on top
of this package without becoming part of the rules model.

## Current Rule Model

The initial engine encodes these rules:

1. Each player starts with five dice.
2. On a turn, the active player rolls all dice they currently hold.
3. `PANDA` dice are passed to the next player.
4. `WATER` dice leave the game.
5. `BAMBOO` and `BLANK` dice stay with the active player.
6. The first player with zero dice wins.

If your physical copy uses different face names or turn effects, the model is
small enough to adjust before the first release.

## Build

```bash
mvn test
```

## Publishing Notes

The Maven build is prepared for Maven Central with:

- source jar generation
- Dokka javadoc jar generation
- GPG artifact signing
- Sonatype Central publishing plugin

Signing is skipped by default for local development. Use `-Dgpg.skip=false` when
running a release build with your Maven Central and GPG credentials configured.
