package com.rm.infill.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.rm.infill.sim.Advice
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Text that's put in the screen's language when it's shown, so a card can be
 * put together off the screen's thread. What it's made from is taken as it's made.
 */
internal fun interface Words {
    @Composable
    fun text(): String
}

internal fun raw(text: String) = Words { text }

/** As [stringResource]. An argument can be [Words] too. */
internal fun say(text: StringResource, vararg with: Any) = Words { stringResource(text, *shown(with)) }

/** As [pluralStringResource]. An argument can be [Words] too. */
internal fun sayMany(text: PluralStringResource, count: Int, vararg with: Any) = Words { pluralStringResource(text, count, *shown(with)) }

internal fun sayMoney(amount: Long) = Words { moneyText(amount) }

internal fun sayAdvice(advice: Advice) = Words { adviceText(advice) }

internal fun sayList(items: List<Words>) = Words { listText(items.map { it.text() }) }

/** A line of parts with dots between, or null for none. */
internal fun sayLine(parts: List<Words>): Words? = if (parts.isEmpty()) null else Words { parts.map { it.text() }.joinToString(" · ") }

@Composable
private fun shown(with: Array<out Any>): Array<Any> = with.map { if (it is Words) it.text() else it }.toTypedArray()

internal class PillWords(val glyph: Glyph, val text: Words, val tone: Tone)

internal class StatWords(
    val glyph: Glyph, val label: Words, val value: Words, val fraction: Float? = null, val tone: Tone = Tone.Plain,
    val parts: List<Pair<Int, Color>>? = null, val wide: Boolean = false,
)

internal class ActionWords(val glyph: Glyph, val text: Words, val detail: Words? = null, val confirm: Boolean = false, val onClick: () -> Unit)
