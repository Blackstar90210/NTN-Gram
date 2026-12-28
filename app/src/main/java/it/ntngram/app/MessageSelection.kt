package it.ntngram.app

import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.MessageActions
import it.ntngram.app.tdlib.MessageItem

// La selezione di più messaggi in una chat: le regole, senza interfaccia. I messaggi scelti sono tenuti per
// intero, così restano scelti anche quando scorrendo escono dal tratto di chat caricato.

// Quanti se ne possono scegliere insieme: è il limite di Telegram per inoltro ed eliminazione.
internal const val SELECTION_MAX = 100

// Aggiunge o toglie insieme un messaggio, o tutto il suo album. null se si supererebbe il massimo.
internal fun Map<Long, MessageItem>.toggled(group: List<MessageItem>): Map<Long, MessageItem>? {
    if (group.any { it.id in this }) return this - group.map { it.id }.toSet()
    if (size + group.size > SELECTION_MAX) return null
    return this + group.associateBy { it.id }
}

// Dopo un cambiamento della chat: gli scelti si aggiornano, e quelli eliminati nel frattempo si tolgono.
// loaded va dal più recente al più vecchio. Chi è fuori dal tratto caricato resta com'era.
internal fun Map<Long, MessageItem>.stillThere(
    loaded: List<MessageItem>,
    reachedStart: Boolean,
    reachedEnd: Boolean,
): Map<Long, MessageItem> {
    if (isEmpty() || loaded.isEmpty()) return this
    val present = loaded.associateBy { it.id }
    val newest = loaded.first().id
    val oldest = loaded.last().id
    return entries.mapNotNull { (id, old) ->
        val found = present[id]
        val gone = found == null && (id >= oldest || reachedStart) && (id <= newest || reachedEnd)
        if (gone) null else id to (found ?: old)
    }.toMap()
}

// Il testo da copiare, dal messaggio più vecchio al più recente, con una riga vuota tra l'uno e l'altro.
internal fun copiedText(selected: Collection<MessageItem>): String = selected
    .filter { it.kind != ContentKind.Sticker && it.text.isNotBlank() }
    .sortedBy { it.id }
    .joinToString("\n\n") { it.text }

// Cosa si può fare con tutti i messaggi scelti insieme: basta che uno non lo permetta e l'azione non c'è.
internal data class SelectionActions(
    val canCopy: Boolean,
    val canForward: Boolean,
    val canDeleteForSelf: Boolean,
    val canDeleteForAll: Boolean,
) {
    val canDelete get() = canDeleteForSelf || canDeleteForAll
}

// null finché Telegram non ha detto per ognuno cosa permette.
internal fun selectionActions(selected: Collection<MessageItem>, properties: Map<Long, MessageActions>): SelectionActions? {
    if (selected.isEmpty()) return null
    val all = selected.map { properties[it.id] ?: return null }
    return SelectionActions(
        canCopy = all.all { it.canCopy } && copiedText(selected).isNotEmpty(),
        canForward = all.all { it.canForward },
        canDeleteForSelf = all.all { it.canDeleteForSelf },
        canDeleteForAll = all.all { it.canDeleteForAll },
    )
}
