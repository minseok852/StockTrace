package com.example.stocktrace.account

import android.app.Activity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import com.example.stocktrace.home.ui.Art
import androidx.credentials.*
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.stocktrace.R
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AccountScreen(
    activity: Activity,
    firebase: FirebaseApp? = remember(activity) {
        FirebaseApp.getApps(activity).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
    },
    favorites: FavoritesDestination? = null,
    chooseGoogleAccount: suspend (Activity, FirebaseAuth) -> String = ::signInWithGoogle,
    // Home and search can supply their own rows and place the same heart beside each stock.
    stockRows: (@Composable (heart: @Composable (String) -> Unit) -> Unit)? = null
) {
    if (firebase == null) {
        if (favorites != null) {
            FavoritesScreen(emptyList(), false, null, "관심 목록을 사용하려면 Firebase 앱 설정을 연결해 주세요.",
                null, favorites.search, favorites.openStock) {}
            return
        }
        if (stockRows != null) {
            stockRows { code -> AccountHeart(code, false, false) {} }
            return
        }
        MyAccountScreen(
            MyAccountState(signedIn = false, configured = false,
                error = "Google 로그인을 사용하려면 Firebase 앱 설정을 연결해 주세요."),
            onLogin = {}, onLogout = {}
        )
        return
    }
    val auth = remember(firebase) { FirebaseAuth.getInstance(firebase) }
    val scope = rememberCoroutineScope()
    val credentials = remember(activity) { CredentialManager.create(activity) }
    var revision by remember { mutableIntStateOf(0) }
    val usesFavorites = favorites != null || stockRows != null
    val session = remember(firebase, usesFavorites) {
        if (usesFavorites) FavoritesSession(FirestoreFavorites(FirebaseFirestore.getInstance(firebase))) { revision++ }
        else null
    }
    var user by remember(auth) { mutableStateOf(auth.currentUser?.takeUnless { it.isAnonymous }) }
    var signingIn by remember { mutableStateOf(false) }
    var guestFavorite by rememberSaveable { mutableStateOf<String?>(null) }
    var loginError by remember { mutableStateOf<String?>(null) }
    DisposableEffect(auth, session) {
        val listener = FirebaseAuth.AuthStateListener {
            user = it.currentUser?.takeUnless { account -> account.isAnonymous }
            if (user != null) guestFavorite = null
            session?.accountChanged(user?.uid)
        }
        auth.addAuthStateListener(listener)
        onDispose {
            auth.removeAuthStateListener(listener)
            session?.cancelLogin()
            session?.accountChanged(null)
        }
    }
    fun login(code: String?) {
        if (signingIn) return
        signingIn = true
        loginError = null
        session?.beginLogin(code)
        scope.launch {
            try {
                val uid = chooseGoogleAccount(activity, auth)
                if (auth.currentUser?.takeUnless { it.isAnonymous }?.uid == uid) session?.loginSucceeded(uid)
                else session?.cancelLogin()
            } catch (_: GetCredentialCancellationException) {
                session?.cancelLogin()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                session?.cancelLogin()
                loginError = "Google 로그인에 실패했습니다. 계정과 연결 설정을 확인해 주세요."
            } finally {
                signingIn = false
            }
        }
    }
    if (session == null) {
        MyAccountScreen(
            MyAccountState(
                signedIn = user != null,
                displayName = user?.displayName,
                email = user?.email,
                photoUrl = user?.photoUrl?.toString(),
                signingIn = signingIn,
                error = loginError
            ),
            onLogin = { login(null) },
            onLogout = {
                auth.signOut()
                user = null
                loginError = null
                scope.launch { runCatching { credentials.clearCredentialState(ClearCredentialStateRequest()) } }
            }
        )
        return
    }
    revision
    val codes = session.codes
    val busy = session.busy
    val heartsEnabled = !signingIn && guestFavorite == null && (user == null || session.ready)
    val heart: @Composable (String) -> Unit = { code ->
        val selected = code in codes
        AccountHeart(code, selected, heartsEnabled && code !in busy) {
            if (auth.currentUser?.takeUnless { it.isAnonymous } == null) {
                if (!signingIn && guestFavorite == null) guestFavorite = code
            } else session.setFavorite(code, !selected)
        }
    }
    guestFavorite?.let { code ->
        GuestFavoriteLoginSheet(onDismiss = { guestFavorite = null }, onContinue = {
            if (guestFavorite == code) {
                guestFavorite = null
                login(code)
            }
        })
    }
    if (stockRows != null) {
        Column {
            (loginError ?: session.error)?.let { Text(it) }
            if (session.readFailed) TextButton(onClick = session::retryWatch) { Text("관심 목록 다시 시도") }
            stockRows(heart)
        }
        return
    }
    val api = remember { AccountStocks(activity.getString(R.string.account_stock_api)) }
    if (favorites != null) {
        key(user?.uid) {
            FavoritesRoute(api, favorites, codes, user == null || session.confirmedEmpty, session.ready,
                loginError ?: session.error, if (session.readFailed) session::retryWatch else null, heart)
        }
    }
}

@Composable
internal fun AccountHeart(code: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).toggleable(selected, enabled, role = Role.Checkbox) { onClick() }
        .semantics {
            contentDescription = code + if (selected) " 관심 해제" else " 관심 등록"
            stateDescription = if (selected) "등록됨" else "미등록"
        }, contentAlignment = Alignment.Center) {
        Art(if (selected) R.drawable.stock_heart_selected else R.drawable.stock_heart, 22)
    }
}

private suspend fun signInWithGoogle(activity: Activity, auth: FirebaseAuth): String {
    val id = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
    check(id != 0)
    val option = GetSignInWithGoogleOption.Builder(activity.getString(id)).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val selected = CredentialManager.create(activity).getCredential(activity, request).credential
    val token = GoogleIdTokenCredential.createFrom(selected.data).idToken
    val result = auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).awaitResult()
    return checkNotNull(result.user?.uid)
}

private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitResult(): T =
    kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
        addOnCompleteListener {
            if (continuation.isActive) continuation.resumeWith(
                if (it.isSuccessful) Result.success(it.result)
                else Result.failure(it.exception ?: IllegalStateException("로그인 실패"))
            )
        }
    }
