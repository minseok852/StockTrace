package com.example.stocktrace.account

import org.junit.Assert.*
import org.junit.Test

class FavoritesTest {
    private val listeners = mutableListOf<(Set<String>) -> Unit>()
    private val writes = mutableListOf<Triple<String, String, Boolean>>()
    private var removals = 0
    private var failWatch: () -> Unit = {}
    private val session = FavoritesSession(object : FavoriteStore {
        override fun watch(uid: String, changed: (Set<String>) -> Unit, failed: () -> Unit): () -> Unit {
            listeners += changed
            failWatch = failed
            return { removals++ }
        }
        override fun save(uid: String, code: String, present: Boolean, done: (Boolean) -> Unit) {
            writes += Triple(uid, code, present)
            done(true)
        }
    }) {}

    @Test fun cancellationThenSuccessfulLoginWritesOnlyTheNewTargetOnce() {
        session.beginLogin("000660")
        session.cancelLogin()
        session.beginLogin("005930")
        session.accountChanged("A")
        session.loginSucceeded("A")
        session.loginSucceeded("A")
        assertEquals(listOf(Triple("A", "005930", true)), writes)
    }

    @Test fun oldSubscriptionCannotRestoreHeartsAfterSwitchOrLogout() {
        session.accountChanged("A")
        listeners[0](setOf("005930"))
        session.accountChanged("B")
        listeners[0](setOf("005930"))
        assertTrue(session.codes.isEmpty())
        listeners[1](setOf("000660"))
        assertEquals(setOf("000660"), session.codes)
        session.accountChanged(null)
        listeners[1](setOf("000660"))
        assertTrue(session.codes.isEmpty())
        assertEquals(2, removals)
        assertTrue(writes.isEmpty())
    }

    @Test fun subscriptionFailureRequiresFreshSnapshotBeforeToggling() {
        session.accountChanged("A")
        assertFalse(session.ready)
        failWatch()
        assertNotNull(session.error)
        session.retryWatch()
        listeners.first()(setOf("stale"))
        assertFalse(session.ready)
        listeners.last()(setOf("005930"))
        assertTrue(session.ready)
        session.setFavorite("005930", false)
        assertEquals(listOf(Triple("A", "005930", false)), writes)
    }
}
