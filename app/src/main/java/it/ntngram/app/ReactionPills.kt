package it.ntngram.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import it.ntngram.app.tdlib.ReactionItem

// Una reazione sotto un messaggio. fresh: è arrivata con il messaggio già sullo schermo, quindi spunta con la molla.
// leaving: è stata tolta e si sta ritirando.
internal data class ReactionPill(val reaction: ReactionItem, val fresh: Boolean = false, val leaving: Boolean = false)

internal const val PILL_SMALL = 0.3f
internal const val PILL_LEAVE_MS = 140

// Le reazioni di adesso, più quelle appena tolte, che restano al loro posto finché non si sono ritirate.
internal fun mergePills(old: List<ReactionPill>, now: List<ReactionItem>): List<ReactionPill> {
    val before = old.associateBy { it.reaction.key }
    val result = now.map { ReactionPill(it, fresh = before[it.key]?.fresh ?: true) }.toMutableList()
    val keys = now.mapTo(HashSet()) { it.key }
    old.forEachIndexed { index, pill ->
        if (pill.reaction.key !in keys) result.add(index.coerceAtMost(result.size), pill.copy(leaving = true))
    }
    return result
}

internal class ReactionPills(first: List<ReactionItem>) {
    private var pills = first.map { ReactionPill(it) }
    private var last = first
    var removed by mutableIntStateOf(0)
        private set

    fun update(now: List<ReactionItem>): List<ReactionPill> {
        if (now != last) {
            pills = mergePills(pills, now)
            last = now
        }
        return pills
    }

    fun remove(key: String) {
        pills = pills.filterNot { it.leaving && it.reaction.key == key }
        removed++
    }
}

// Quando il messaggio entra nello schermo le sue reazioni ci sono già tutte: si anima solo ciò che cambia dopo.
@Composable
internal fun rememberReactionPills(messageId: Long, reactions: List<ReactionItem>): ReactionPills =
    remember(messageId) { ReactionPills(reactions) }
