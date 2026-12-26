package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagedPeopleTest {
    @Test
    fun `i permessi di un amministratore che non si vedono restano com'erano`() {
        val rights = TdApi.ChatAdministratorRights().apply {
            canPostStories = true
            isAnonymous = true
            canDeleteMessages = true
            canPromoteMembers = true
        }
        // Chi salva non può nominare amministratori: quella voce non la vede e non la cambia.
        rights.with(setOf(AdminRight.Pin), adminRightsFor(ManagedKind.Group) - AdminRight.Promote)
        assertTrue(rights.canPostStories)
        assertTrue(rights.isAnonymous)
        assertTrue(rights.canManageChat)
        assertFalse(rights.canDeleteMessages)
        assertEquals(setOf(AdminRight.Pin, AdminRight.Promote), rights.toSet())
    }

    @Test
    fun `ogni permesso di un amministratore va e torna da solo`() {
        AdminRight.entries.forEach { right ->
            assertEquals(setOf(right), TdApi.ChatAdministratorRights().with(setOf(right), AdminRight.entries).toSet())
        }
    }

    @Test
    fun `ogni permesso dei membri va e torna da solo`() {
        MemberPermission.entries.forEach { permission ->
            assertEquals(setOf(permission), TdApi.ChatPermissions().with(setOf(permission)).toSet())
        }
    }

    @Test
    fun `cambiare una voce non tocca le altre`() {
        val permissions = TdApi.ChatPermissions().apply {
            canSendBasicMessages = true
            canSendPolls = false
            canSendPhotos = true
            canReactToMessages = true
        }
        permissions.with(setOf(MemberPermission.Write, MemberPermission.Pin))
        assertTrue(permissions.canPinMessages)
        assertFalse(permissions.canSendPolls)
        // Solo foto, senza video: la voce risulta spenta e non è stata toccata.
        assertTrue(permissions.canSendPhotos)
        assertTrue(permissions.canReactToMessages)
    }

    @Test
    fun `chi non puo scrivere non manda nemmeno sticker e sondaggi`() {
        val permissions = TdApi.ChatPermissions().with(MemberPermission.entries.toSet())
        permissions.with(MemberPermission.entries.toSet() - MemberPermission.Write)
        assertFalse(permissions.canSendOtherMessages)
        assertFalse(permissions.canSendPolls)
        assertTrue(permissions.canSendPhotos)
    }
}
