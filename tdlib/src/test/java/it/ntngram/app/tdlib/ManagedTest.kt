package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagedTest {
    private val store = ChatStore()
    private val owner = TdApi.ChatMemberStatusCreator(false, true)
    private val admin = TdApi.ChatMemberStatusAdministrator(false, TdApi.ChatAdministratorRights())
    private val member = TdApi.ChatMemberStatusMember(0)

    private fun supergroup(id: Long, title: String, status: TdApi.ChatMemberStatus, channel: Boolean, direct: Boolean = false) {
        store.handle(TdApi.UpdateSupergroup(TdApi.Supergroup().apply {
            this.id = id
            this.status = status
            isChannel = channel
            isDirectMessagesGroup = direct
        }))
        chat(-1000 - id, title, TdApi.ChatTypeSupergroup(id, channel))
    }

    private fun basic(id: Long, title: String, status: TdApi.ChatMemberStatus, active: Boolean = true) {
        store.handle(TdApi.UpdateBasicGroup(TdApi.BasicGroup(id, 3, status, active, 0)))
        chat(-id, title, TdApi.ChatTypeBasicGroup(id))
    }

    private fun chat(id: Long, title: String, type: TdApi.ChatType) {
        store.handle(TdApi.UpdateNewChat(TdApi.Chat().apply {
            this.id = id
            this.title = title
            this.type = type
            positions = emptyArray()
        }))
    }

    @Test
    fun `solo quelli di cui si e proprietari o amministratori, prima i propri`() {
        supergroup(1, "Zeta", owner, channel = true)
        supergroup(2, "Alfa", admin, channel = true)
        supergroup(3, "Solo lettore", member, channel = true)
        basic(4, "Beta", owner)
        assertEquals(listOf("Beta", "Zeta", "Alfa"), store.managedNow().map { it.title })
        assertEquals(listOf(ManagedKind.Group, ManagedKind.Channel, ManagedKind.Channel), store.managedNow().map { it.kind })
    }

    @Test
    fun `non i gruppi passati a supergruppo e non i messaggi a un canale`() {
        basic(5, "Vecchio", owner, active = false)
        supergroup(6, "Messaggi", owner, channel = false, direct = true)
        assertTrue(store.managedNow().isEmpty())
    }

    @Test
    fun `numero di persone, richieste e nome si aggiornano`() {
        supergroup(7, "Prima", owner, channel = true)
        val id = store.managedNow().single().id
        store.handle(TdApi.UpdateSupergroupFullInfo(7, TdApi.SupergroupFullInfo().apply { memberCount = 1284 }))
        store.handle(TdApi.UpdateChatPendingJoinRequests(id, TdApi.ChatJoinRequestsInfo(4, longArrayOf())))
        store.handle(TdApi.UpdateChatTitle(id, "Dopo"))
        val item = store.managedNow().single()
        assertEquals(1284, item.people)
        assertEquals(4, item.requests)
        assertEquals("Dopo", item.title)
    }

    @Test
    fun `chi smette di essere amministratore non lo vede piu`() {
        supergroup(8, "Offerte", admin, channel = true)
        assertEquals(1, store.managedNow().size)
        store.handle(TdApi.UpdateSupergroup(TdApi.Supergroup().apply { id = 8; status = member; isChannel = true }))
        assertTrue(store.managedNow().isEmpty())
    }
}
