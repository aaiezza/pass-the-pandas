package games.passthepandas.presentation.ascii

import games.core.PlayerId
import games.core.Progression
import games.core.TransitionCause
import games.passthepandas.DieFace
import games.passthepandas.DistributePandas
import games.passthepandas.PassThePandasEvent
import games.passthepandas.PassThePandasState
import games.passthepandas.PassThePandasStatus
import games.passthepandas.RollDice

sealed interface PassThePandasAsciiComponent {
    data class PlayerDice(val player: PlayerId) : PassThePandasAsciiComponent

    data object BambooForest : PassThePandasAsciiComponent

    data object RemovedDice : PassThePandasAsciiComponent

    data object PendingPandas : PassThePandasAsciiComponent
}

data class PassThePandasComponentAnnotation(
    val component: PassThePandasAsciiComponent,
    val marker: Char,
    val description: String,
) {
    init {
        require(marker in 'A'..'Z' || marker in 'a'..'z' || marker in '0'..'9') {
            "An ASCII annotation marker must be a letter or digit."
        }
        require(description.isNotBlank()) { "An ASCII annotation requires a description." }
    }
}

class PassThePandasAsciiAnnotations private constructor(
    components: List<PassThePandasComponentAnnotation>,
) {
    internal val components = components.toList()

    init {
        require(
            this.components.map(PassThePandasComponentAnnotation::component).distinct().size ==
                this.components.size,
        ) {
            "A Pass the Pandas component may have only one ASCII annotation."
        }
        require(
            this.components.map(PassThePandasComponentAnnotation::marker).distinct().size ==
                this.components.size,
        ) {
            "ASCII annotation markers must be unique."
        }
    }

    companion object {
        val None = PassThePandasAsciiAnnotations(emptyList())

        fun of(vararg annotations: PassThePandasComponentAnnotation) = PassThePandasAsciiAnnotations(annotations.toList())
    }
}

fun PassThePandasState.renderAscii(
    label: String = "Pass the Pandas state",
    annotations: PassThePandasAsciiAnnotations = PassThePandasAsciiAnnotations.None,
): String = PassThePandasAsciiRenderer.renderState(label, this, annotations)

fun Progression<PassThePandasState, PassThePandasEvent>.renderAscii(): String = PassThePandasAsciiRenderer.renderProgression(this)

fun DieFace.renderAscii(): String = when (this) {
    DieFace.PANDA -> "🐼"
    DieFace.WATER -> "💧"
    DieFace.BAMBOO -> "🌱"
    DieFace.BLANK -> "◻️"
}

internal object PassThePandasAsciiRenderer {
    fun renderProgression(progression: Progression<PassThePandasState, PassThePandasEvent>): String = buildString {
        progression.steps.forEachIndexed { index, step ->
            val cause = when (val cause = step.cause) {
                is TransitionCause.PlayerDriven -> when (cause.intent) {
                    RollDice -> "Player-driven: ${cause.actor.value} rolls"
                    is DistributePandas -> "Player-driven: ${cause.actor.value} distributes pandas"
                    else -> error("Unsupported intent: ${cause.intent}")
                }

                is TransitionCause.RuleDriven -> "Rule-driven: ${cause.rule.value}"
            }
            appendLine("  Step ${index + 1} - $cause")
            step.events.forEach { appendLine("    ${describe(it, step.resultingState)}") }
            appendLine(
                renderState(
                    "Resulting state",
                    step.resultingState,
                    PassThePandasAsciiAnnotations.None,
                ).prependIndent("    "),
            )
        }
    }.trimEnd()

    fun renderState(
        label: String,
        state: PassThePandasState,
        annotations: PassThePandasAsciiAnnotations,
    ): String = buildString {
        appendLine(label)
        appendLine("Status: ${describe(state.status)}")
        appendLine(renderPlayers(state, annotations))
        appendLine()
        appendLine(renderResources(state, annotations))
        appendLine("Turn owner: ${state.turnOwner?.value ?: "none"}")
        appendLine("Decision actors: ${state.decisionActors.joinToString { it.value }.ifEmpty { "none" }}")
        if (annotations.components.isNotEmpty()) {
            appendLine()
            appendLine("Annotations:")
            annotations.components.forEach { annotation ->
                appendLine(
                    "[${annotation.marker}] ${annotation.description} — ${annotation.component.describe()}",
                )
            }
        }
    }.trimEnd()

    private fun renderPlayers(
        state: PassThePandasState,
        annotations: PassThePandasAsciiAnnotations,
    ): String {
        val annotationsByComponent =
            annotations.components.associateBy(PassThePandasComponentAnnotation::component)
        val playerWidth = maxOf("Player".length, state.registry.turnOrder.maxOf { it.value.length })
        val placeWidth = maxOf("Place".length, state.placements.size.toString().length)
        val diceWidth = maxOf("Dice".length, state.diceByPlayer.values.maxOf { it.toString().length } + 3)
        val border = tableBorder(playerWidth, diceWidth, placeWidth)

        return buildString {
            appendLine("Players")
            appendLine(border.top)
            appendLine(tableRow("Player", "Dice", "Place", playerWidth, diceWidth, placeWidth))
            appendLine(border.middle)
            state.registry.turnOrder.forEachIndexed { index, player ->
                val component = PassThePandasAsciiComponent.PlayerDice(player)
                val marker = annotationsByComponent[component]?.marker
                val dice = state.diceHeldBy(player).withMarker(marker)
                val place = state.placements.indexOf(player).takeIf { it >= 0 }?.plus(1)?.toString().orEmpty()
                appendLine(tableRow(player.value, dice, place, playerWidth, diceWidth, placeWidth))
                if (index < state.registry.turnOrder.lastIndex) appendLine(border.middle)
            }
            append(border.bottom)
        }
    }

    private fun renderResources(
        state: PassThePandasState,
        annotations: PassThePandasAsciiAnnotations,
    ): String {
        val annotationsByComponent =
            annotations.components.associateBy(PassThePandasComponentAnnotation::component)
        val rows = listOf(
            "Bamboo forest" to (
                state.bambooForestDice to
                    PassThePandasAsciiComponent.BambooForest
                ),
            "Removed" to (state.removedDice to PassThePandasAsciiComponent.RemovedDice),
            "Pending pandas" to (state.pendingPandas to PassThePandasAsciiComponent.PendingPandas),
        )
        val labelWidth = rows.maxOf { it.first.length }
        val countWidth = maxOf("Dice".length, rows.maxOf { it.second.first.toString().length } + 3)
        val border = tableBorder(labelWidth, countWidth)

        return buildString {
            appendLine("Shared resources")
            appendLine(border.top)
            appendLine(tableRow("Pool", "Dice", widths = intArrayOf(labelWidth, countWidth)))
            appendLine(border.middle)
            rows.forEachIndexed { index, (label, valueAndComponent) ->
                val (value, component) = valueAndComponent
                val marker = annotationsByComponent[component]?.marker
                appendLine(
                    tableRow(
                        label,
                        value.withMarker(marker),
                        widths = intArrayOf(labelWidth, countWidth),
                    ),
                )
                if (index < rows.lastIndex) appendLine(border.middle)
            }
            append(border.bottom)
        }
    }

    private fun describe(
        event: PassThePandasEvent,
        state: PassThePandasState,
    ): String = when (event) {
        is PassThePandasEvent.DiceRolled ->
            event.faces.joinToString(prefix = "Rolled: ") { it.renderAscii() }

        is PassThePandasEvent.RollResolved -> buildString {
            append(
                "Removed ${event.removedDice}, forest +${event.bambooDice}/-${event.forestDiceTaken}, " +
                    "kept ${event.keptDice}",
            )
            if (event.pendingPandas > 0) append("; awaiting distribution of ${event.pendingPandas} panda(s)")
        }

        is PassThePandasEvent.PandasDistributed -> {
            val assignments = state.registry.turnOrder
                .filter(event.assignments::containsKey)
                .joinToString { player -> "${player.value}→${event.assignments.getValue(player)}" }
            "Passed ${event.assignments.values.sum()} ($assignments)"
        }

        is PassThePandasEvent.TurnCompleted -> buildString {
            event.newPlacements.forEach { placement ->
                append("${placement.player.value} takes place ${placement.place}. ")
            }
            append("Turn passes to ${event.nextPlayer.value}")
        }

        is PassThePandasEvent.GameCompleted -> buildString {
            event.newPlacements.forEach { placement ->
                append("${placement.player.value} takes place ${placement.place}. ")
            }
            append("Game complete; ${event.winner.value} wins")
        }
    }

    private fun describe(status: PassThePandasStatus): String = when (status) {
        is PassThePandasStatus.AwaitingRoll -> "awaiting roll"

        is PassThePandasStatus.ResolvingRoll -> "resolving ${status.player.value}'s roll"

        is PassThePandasStatus.AwaitingPandaDistribution ->
            "awaiting ${status.turn.owner.value}'s distribution of ${status.pandas} panda(s)"

        is PassThePandasStatus.ResolvingPandaDistribution ->
            "resolving ${status.player.value}'s panda distribution"

        is PassThePandasStatus.Completed -> "complete; ${status.winner.value} won"
    }

    private fun PassThePandasAsciiComponent.describe(): String = when (this) {
        is PassThePandasAsciiComponent.PlayerDice -> "${player.value}'s dice"
        PassThePandasAsciiComponent.BambooForest -> "bamboo forest"
        PassThePandasAsciiComponent.RemovedDice -> "removed dice"
        PassThePandasAsciiComponent.PendingPandas -> "pending pandas"
    }

    private fun Int.withMarker(marker: Char?): String = if (marker == null) toString() else "$this[$marker]"

    private fun tableRow(
        vararg values: String,
        widths: IntArray,
    ): String = values.mapIndexed { index, value -> " ${value.padEnd(widths[index])} " }
        .joinToString("│", prefix = "│", postfix = "│")

    private fun tableRow(
        first: String,
        second: String,
        third: String,
        firstWidth: Int,
        secondWidth: Int,
        thirdWidth: Int,
    ): String = tableRow(first, second, third, widths = intArrayOf(firstWidth, secondWidth, thirdWidth))

    private fun tableBorder(vararg widths: Int): TableBorder {
        val segments = widths.map { "─".repeat(it + 2) }
        return TableBorder(
            top = segments.joinToString("┬", prefix = "┌", postfix = "┐"),
            middle = segments.joinToString("┼", prefix = "├", postfix = "┤"),
            bottom = segments.joinToString("┴", prefix = "└", postfix = "┘"),
        )
    }

    private data class TableBorder(
        val top: String,
        val middle: String,
        val bottom: String,
    )
}
