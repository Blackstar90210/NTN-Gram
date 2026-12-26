package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagedRulesTest {
    private val some = TdApi.ChatAvailableReactionsSome(arrayOf(TdApi.ReactionTypeEmoji("👍"), TdApi.ReactionTypeCustomEmoji(7)), 3)
    private val admin = TdApi.ChatMemberStatusAdministrator(true, TdApi.ChatAdministratorRights())
    private val member = TdApi.ChatMemberStatusMember(0)
    private val banned = TdApi.ChatMemberStatusBanned(0)

    @Test
    fun `le reazioni si leggono in tre modi`() {
        assertEquals(ReactionsMode.All, TdApi.ChatAvailableReactionsAll(11).toReactions().mode)
        assertEquals(ReactionsMode.None, TdApi.ChatAvailableReactionsSome(emptyArray(), 11).toReactions().mode)
        assertEquals(ChatReactions(ReactionsMode.Some, listOf("👍"), 1), some.toReactions())
    }

    @Test
    fun `cambiando le emoji restano quelle personalizzate e il numero per messaggio`() {
        val new = ChatReactions(ReactionsMode.Some, listOf("🔥", "👏")).toTdApi(some) as TdApi.ChatAvailableReactionsSome
        assertEquals(3, new.maxReactionCount)
        assertEquals(ChatReactions(ReactionsMode.Some, listOf("🔥", "👏"), 1), new.toReactions())
    }

    @Test
    fun `nessuna reazione toglie anche quelle personalizzate`() {
        val new = ChatReactions(ReactionsMode.None, listOf("👍")).toTdApi(some) as TdApi.ChatAvailableReactionsSome
        assertTrue(new.reactions.isEmpty())
        assertEquals(11, (ChatReactions().toTdApi(null) as TdApi.ChatAvailableReactionsAll).maxReactionCount)
    }

    @Test
    fun `nominare, cambiare e togliere un amministratore sono tre azioni diverse`() {
        assertEquals(EventKind.Promoted, TdApi.ChatEventMemberPromoted(1, member, admin).kind())
        assertEquals(EventKind.RightsChanged, TdApi.ChatEventMemberPromoted(1, admin, admin).kind())
        assertEquals(EventKind.Demoted, TdApi.ChatEventMemberPromoted(1, admin, member).kind())
    }

    @Test
    fun `rimuovere, sbloccare e limitare sono tre azioni diverse`() {
        val person = TdApi.MessageSenderUser(1)
        assertEquals(EventKind.Removed, TdApi.ChatEventMemberRestricted(person, member, banned).kind())
        assertEquals(EventKind.Unblocked, TdApi.ChatEventMemberRestricted(person, banned, member).kind())
        assertEquals(EventKind.Restricted, TdApi.ChatEventMemberRestricted(person, member, TdApi.ChatMemberStatusRestricted()).kind())
    }

    @Test
    fun `senza filtro si chiedono tutte le azioni`() {
        assertNull(EventFilter.All.toTdApi())
        assertTrue(EventFilter.People.toTdApi()!!.memberJoins)
        assertTrue(!EventFilter.People.toTdApi()!!.messageDeletions)
    }
}
