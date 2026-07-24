package games.passthepandas.presentation.ascii

import games.core.GameEngine
import games.core.PlayerId
import games.passthepandas.DiceSource
import games.passthepandas.DieFace
import games.passthepandas.PassThePandas
import games.passthepandas.RollDice
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PassThePandasAsciiTest {
    private val ada = PlayerId("Ada")
    private val grace = PlayerId("Grace")
    private val katherine = PlayerId("Katherine")

    @Test
    fun `state rendering accepts player and shared-resource annotations`() {
        val (game, initial) = PassThePandas.newGame(
            players = listOf(ada, grace, katherine),
            diceSource = DiceSource { count ->
                listOf(DieFace.PANDA, DieFace.BAMBOO) + List(count - 2) { DieFace.BLANK }
            },
        )
        val state = GameEngine(game).play(initial, ada, RollDice)
        val annotations = PassThePandasAsciiAnnotations.of(
            PassThePandasComponentAnnotation(
                PassThePandasAsciiComponent.PlayerDice(ada),
                'A',
                "roller's retained dice",
            ),
            PassThePandasComponentAnnotation(
                PassThePandasAsciiComponent.BambooForest,
                'B',
                "bamboo moved here",
            ),
            PassThePandasComponentAnnotation(
                PassThePandasAsciiComponent.PendingPandas,
                'C',
                "must be distributed",
            ),
        )

        val rendered = state.renderAscii("Annotated roll", annotations)

        assertTrue("│ Ada       │ 4[A] │" in rendered)
        assertTrue("│ Bamboo forest  │ 1[B]" in rendered)
        assertTrue("│ Pending pandas │ 1[C]" in rendered)
        assertTrue("[A] roller's retained dice — Ada's dice" in rendered)
        assertTrue("[B] bamboo moved here — bamboo forest" in rendered)
        assertTrue("[C] must be distributed — pending pandas" in rendered)
        assertEquals(4, state.diceHeldBy(ada))
        assertEquals(1, state.bambooForestDice)
        assertEquals(1, state.pendingPandas)
    }

    @Test
    fun `annotation overlays reject duplicate components markers and invalid descriptions`() {
        val first = PassThePandasAsciiComponent.PlayerDice(ada)
        val second = PassThePandasAsciiComponent.PlayerDice(grace)

        assertThrows(IllegalArgumentException::class.java) {
            PassThePandasAsciiAnnotations.of(
                PassThePandasComponentAnnotation(first, 'A', "first"),
                PassThePandasComponentAnnotation(first, 'B', "same component"),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PassThePandasAsciiAnnotations.of(
                PassThePandasComponentAnnotation(first, 'A', "first"),
                PassThePandasComponentAnnotation(second, 'A', "same marker"),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PassThePandasComponentAnnotation(first, '!', "not alphanumeric")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PassThePandasComponentAnnotation(first, 'é', "not ASCII")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PassThePandasComponentAnnotation(first, 'A', " ")
        }
    }

    @Test
    fun `progression rendering reuses the canonical component tables`() {
        val (game, initial) = PassThePandas.newGame(
            players = listOf(ada, grace),
            diceSource = DiceSource {
                listOf(
                    DieFace.WATER,
                    DieFace.PANDA,
                    DieFace.BAMBOO,
                    DieFace.BLANK,
                    DieFace.WATER,
                    DieFace.BLANK,
                )
            },
        )
        val progression = GameEngine(game).playWithTrace(initial, ada, RollDice)

        val rendered = progression.renderAscii()

        assertTrue("Rolled: 💧, 🐼, 🌱, ◻️, 💧, ◻️" in rendered)
        assertEquals(progression.steps.size, rendered.lines().count { it.trimStart().startsWith("Step ") })
        assertEquals(progression.steps.size, rendered.lines().count { it.trimStart() == "Players" })
        assertEquals(progression.steps.size, rendered.lines().count { it.trimStart() == "Shared resources" })
        assertEquals("🐼", DieFace.PANDA.renderAscii())
        assertEquals("💧", DieFace.WATER.renderAscii())
        assertEquals("🌱", DieFace.BAMBOO.renderAscii())
        assertEquals("◻️", DieFace.BLANK.renderAscii())
    }
}
