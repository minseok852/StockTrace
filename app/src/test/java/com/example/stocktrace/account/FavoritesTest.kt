package com.example.stocktrace.account

import org.junit.Assert.*
import org.junit.Test

class FavoritesTest {
    private val listeners = mutableListOf<(Set<String>, Boolean) -> Unit>()
    private val writes = mutableListOf<Triple<String, String, Boolean>>()
    private var removals = 0
    private var failWatch: (Boolean) -> Unit = {}
    private val session = FavoritesSession(object : FavoriteStore {
        override fun watch(uid: String, changed: (Set<String>, Boolean) -> Unit, failed: (Boolean) -> Unit): () -> Unit {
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
        listeners[0](setOf("005930"), true)
        session.accountChanged("B")
        listeners[0](setOf("005930"), true)
        assertTrue(session.codes.isEmpty())
        listeners[1](setOf("000660"), true)
        assertEquals(setOf("000660"), session.codes)
        session.accountChanged(null)
        listeners[1](setOf("000660"), true)
        assertTrue(session.codes.isEmpty())
        assertEquals(2, removals)
        assertTrue(writes.isEmpty())
    }

    @Test fun subscriptionFailureRequiresFreshSnapshotBeforeToggling() {
        session.accountChanged("A")
        assertFalse(session.ready)
        failWatch(false)
        assertNotNull(session.error)
        session.retryWatch()
        listeners.first()(setOf("stale"), true)
        assertFalse(session.ready)
        listeners.last()(setOf("005930"), true)
        assertTrue(session.ready)
        session.setFavorite("005930", false)
        assertEquals(listOf(Triple("A", "005930", false)), writes)
    }

    @Test fun emptyCacheCannotConfirmAnEmptyAccountOnStartupOrRetry() {
        session.accountChanged("A")
        listeners.last()(emptySet(), false)
        assertFalse("빈 캐시를 서버 조회 성공으로 표시하면 안 된다", session.ready)
        failWatch(true)
        assertNotNull(session.error)
        listeners.last()(emptySet(), false)
        assertNotNull("캐시 재전달 후에도 조회 실패를 유지한다", session.error)
        session.retryWatch()
        listeners.first()(emptySet(), true)
        assertFalse(session.ready)
        listeners.last()(emptySet(), true)
        assertTrue(session.ready)
        assertNull(session.error)
    }

    @Test fun cachedHeartsAreProvisionalAndCannotCrossAccounts() {
        session.accountChanged("A")
        listeners.last()(setOf("005930"), false)
        assertEquals(setOf("005930"), session.codes)
        assertFalse(session.ready)
        failWatch(true)
        assertNotNull(session.error)
        assertEquals(setOf("005930"), session.codes)
        failWatch(false)
        assertTrue(session.codes.isEmpty())
        session.accountChanged("B")
        listeners.first()(setOf("005930"), true)
        assertTrue(session.codes.isEmpty())
        assertFalse(session.ready)
    }

    @Test fun guestLoginKeepsOriginalStockThroughRepeatedLoginRequests() {
        session.beginLogin("005380")
        session.beginLogin(null)
        session.beginLogin("005930")
        session.accountChanged("A")
        session.loginSucceeded("A")
        session.loginSucceeded("A")
        assertEquals(listOf(Triple("A", "005380", true)), writes)
    }

    @Test fun cancelledLoginLeavesOriginalAccountAndListUntouched() {
        session.beginLogin("005930")
        session.cancelLogin()
        session.loginSucceeded("stale")
        assertTrue(writes.isEmpty())
        assertTrue(listeners.isEmpty())
        assertFalse(session.confirmedEmpty)
        session.beginLogin(null)
        session.loginSucceeded("A")
        listeners.single()(setOf("000660"), true)
        assertEquals(setOf("000660"),session.codes)
        assertTrue(writes.isEmpty())
    }

    @Test fun retryKeepsCachedCodesAndOnlyCurrentConfirmedSnapshotCanShowEmpty() {
        session.accountChanged("A")
        listeners.single()(setOf("005930"), false)
        failWatch(true)
        session.retryWatch()
        assertEquals(setOf("005930"),session.codes)
        assertFalse(session.confirmedEmpty)
        listeners.first()(emptySet(), true)
        assertEquals(setOf("005930"),session.codes)
        listeners.last()(emptySet(), false)
        assertFalse(session.confirmedEmpty)
        listeners.last()(emptySet(), true)
        assertTrue(session.confirmedEmpty)
        session.accountChanged(null)
        assertFalse(session.confirmedEmpty)
    }

    @Test fun manualHeartWaitsForConfirmedMembershipAndSkipsDuplicateOperation() {
        session.accountChanged("A")
        listeners.single()(emptySet(), false)
        session.setFavorite("005930", true)
        assertTrue(writes.isEmpty())
        listeners.single()(setOf("005930"), true)
        session.setFavorite("005930", true)
        assertTrue(writes.isEmpty())
        session.setFavorite("005930", false)
        assertEquals(listOf(Triple("A", "005930", false)), writes)
    }

    @Test fun loginCompletionCannotWriteForAnAccountThatIsNoLongerActive() {
        session.beginLogin("005380")
        session.accountChanged("B")
        listeners.single()(setOf("005930"), true)
        session.loginSucceeded("A")
        assertTrue(writes.isEmpty())
        assertEquals(setOf("005930"),session.codes)
        assertEquals(1,listeners.size)
    }
}
