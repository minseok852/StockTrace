package com.example.stocktrace.account

internal interface FavoriteStore {
    fun watch(uid: String, changed: (codes: Set<String>, serverConfirmed: Boolean) -> Unit,
              failed: (keepCachedCodes: Boolean) -> Unit): () -> Unit
    fun save(uid: String, code: String, present: Boolean, done: (Boolean) -> Unit)
}

internal class FavoritesSession(private val store: FavoriteStore, private val changed: () -> Unit) {
    var codes: Set<String> = emptySet()
        private set
    var busy: Set<String> = emptySet()
        private set
    var readFailed = false
        private set
    private var writeError: String? = null
    val error: String?
        get() = if (readFailed) "서버에서 관심 목록을 확인하지 못했습니다." else writeError
    var ready = false
        private set
    val confirmedEmpty: Boolean
        get() = ready && codes.isEmpty() && busy.isEmpty()
    private var owner: String? = null
    private var unsubscribe: (() -> Unit)? = null
    private var generation = 0L
    private var subscription = 0L
    private data class PendingLogin(val stockCode: String?)
    private var pendingLogin: PendingLogin? = null

    fun accountChanged(uid: String?) {
        if (owner == uid) return
        generation++
        if (owner != null) cancelLogin()
        owner = uid
        codes = emptySet()
        busy = emptySet()
        writeError = null
        watch(uid)
    }

    private fun watch(uid: String?) {
        val current = ++subscription
        unsubscribe?.invoke()
        unsubscribe = null
        ready = false
        readFailed = false
        if (uid != null) {
            unsubscribe = store.watch(uid, { values, confirmed ->
                if (current == subscription) {
                    codes = values
                    ready = confirmed
                    if (confirmed) readFailed = false
                    changed()
                }
            }, { keepCachedCodes ->
                if (current == subscription) {
                    if (!keepCachedCodes) codes = emptySet()
                    ready = false
                    readFailed = true
                    changed()
                }
            })
        }
        changed()
    }

    fun retryWatch() {
        owner?.let(::watch)
    }

    fun beginLogin(code: String?) {
        if (pendingLogin == null) pendingLogin = PendingLogin(code)
    }
    fun cancelLogin() { pendingLogin = null }
    fun loginSucceeded(uid: String) {
        val target = pendingLogin ?: return
        cancelLogin()
        if (owner != null && owner != uid) return
        accountChanged(uid)
        val code = target.stockCode ?: return
        // The guest explicitly requested an addition, even if the account's first snapshot is still in flight.
        if (!ready || code !in codes) save(code, true)
    }

    fun setFavorite(code: String, present: Boolean) {
        if (!ready || (code in codes) == present) return
        save(code, present)
    }

    private fun save(code: String, present: Boolean) {
        val uid = owner ?: return
        if (code in busy) return
        val current = generation
        busy += code
        changed()
        store.save(uid, code, present) { success ->
            if (current == generation) {
                busy -= code
                writeError = if (success) null else "관심 종목 변경에 실패했습니다. 다시 시도해 주세요."
                changed()
            }
        }
    }
}
