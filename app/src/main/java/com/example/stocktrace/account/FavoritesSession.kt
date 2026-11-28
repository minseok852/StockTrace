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
    private var owner: String? = null
    private var unsubscribe: (() -> Unit)? = null
    private var generation = 0L
    private var loginTarget: String? = null

    fun accountChanged(uid: String?) {
        if (owner == uid) return
        generation++
        unsubscribe?.invoke()
        unsubscribe = null
        if (owner != null) cancelLogin()
        owner = uid
        ready = false
        codes = emptySet()
        busy = emptySet()
        readFailed = false
        writeError = null
        if (uid != null) {
            val current = generation
            unsubscribe = store.watch(uid, { values, confirmed ->
                if (current == generation) {
                    codes = values
                    ready = confirmed
                    if (confirmed) readFailed = false
                    changed()
                }
            }, { keepCachedCodes ->
                if (current == generation) {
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
        val uid = owner ?: return
        accountChanged(null)
        accountChanged(uid)
    }

    fun beginLogin(code: String?) { loginTarget = code }
    fun cancelLogin() { loginTarget = null }
    fun loginSucceeded(uid: String) {
        accountChanged(uid)
        val code = loginTarget ?: return
        cancelLogin()
        setFavorite(code, true)
    }

    fun setFavorite(code: String, present: Boolean) {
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
