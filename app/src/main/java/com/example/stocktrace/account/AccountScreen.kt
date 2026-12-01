package com.example.stocktrace.account

import android.app.Activity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import com.example.stocktrace.home.ui.Art
import com.example.stocktrace.home.ui.open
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
    onSearch: (() -> Unit)? = null,
    onStock: ((String) -> Unit)? = null,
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
        Text("Google 로그인을 사용하려면 Firebase 앱 설정을 연결해 주세요.")
        return
    }
    val auth = remember { FirebaseAuth.getInstance(firebase) }
    val scope = rememberCoroutineScope()
    val credentials = remember { CredentialManager.create(activity) }
    var revision by remember { mutableIntStateOf(0) }
    val session = remember { FavoritesSession(FirestoreFavorites(FirebaseFirestore.getInstance(firebase))) { revision++ } }
    var user by remember { mutableStateOf(auth.currentUser?.takeUnless { it.isAnonymous }) }
    var signingIn by remember { mutableStateOf(false) }
    var guestFavorite by rememberSaveable { mutableStateOf<String?>(null) }
    var loginError by remember { mutableStateOf<String?>(null) }
    DisposableEffect(session) {
        val listener = FirebaseAuth.AuthStateListener {
            user = it.currentUser?.takeUnless { account -> account.isAnonymous }
            if (user != null) guestFavorite = null
            session.accountChanged(user?.uid)
        }
        auth.addAuthStateListener(listener)
        onDispose {
            auth.removeAuthStateListener(listener)
            session.cancelLogin()
            session.accountChanged(null)
        }
    }
    fun login(code: String?) {
        if (signingIn) return
        signingIn = true
        loginError = null
        session.beginLogin(code)
        scope.launch {
            try {
                val uid = chooseGoogleAccount(activity, auth)
                if (auth.currentUser?.takeUnless { it.isAnonymous }?.uid == uid) session.loginSucceeded(uid)
                else session.cancelLogin()
            } catch (_: GetCredentialCancellationException) {
                session.cancelLogin()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                session.cancelLogin()
                loginError = "Google 로그인에 실패했습니다. 계정과 연결 설정을 확인해 주세요."
            } finally {
                signingIn = false
            }
        }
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
        return
    }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(user?.displayName ?: "마이", style = MaterialTheme.typography.titleLarge)
        user?.email?.let { Text(it) }
        if (user == null) {
            GoogleSignInButton(stringResource(R.string.sign_in_with_google), enabled = !signingIn) { login(null) }
        } else {
            Button(onClick = {
                session.cancelLogin()
                auth.signOut()
                session.accountChanged(null)
                user = null
                scope.launch { runCatching { credentials.clearCredentialState(ClearCredentialStateRequest()) } }
            }) { Text("로그아웃") }
        }
        loginError?.let { Text(it) }
        Row {
            Text("관심 종목", Modifier.align(Alignment.CenterVertically))
            onSearch?.let { TextButton(onClick = it) { Text("종목 검색") } }
        }
        session.error?.let { Text(it) }
        if (user == null) {
            Text("로그인하면 관심 종목을 확인할 수 있습니다.")
            return@Column
        }
        if (!session.ready) {
            if (!session.readFailed) Text("관심 목록을 불러오는 중입니다.")
            else TextButton(onClick = session::retryWatch) { Text("관심 목록 다시 시도") }
            if (codes.isEmpty()) return@Column
            Text("이 기기에 저장된 관심 목록입니다.")
        }
        key(user?.uid) {
            AccountStockList(api, session.codes, onStock, heart)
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

@Composable
private fun AccountStockList(api: AccountStocks, codes: Set<String>,
                             onStock: ((String) -> Unit)?,
                             heart: @Composable (String) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<AccountStock>()) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(codes, attempt) {
        loading = true
        failed = false
        try {
            rows = api.favorites(codes)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            rows = codes.map { AccountStock(it, it, null) }
        } finally {
            loading = false
        }
    }
    if (loading) Text("조회 중")
    if (failed) TextButton(onClick = { attempt++ }) { Text("시세 조회 실패 · 다시 시도") }
    if (!loading && !failed && rows.isEmpty() && codes.isEmpty()) {
        Text("등록한 관심 종목이 없습니다.")
    }
    LazyColumn {
        items(rows.filter { it.code in codes }, key = { it.code }) { stock ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f).open(onStock?.let { { it(stock.code) } }).heightIn(min = 48.dp)) {
                    Text(stock.name + " " + stock.code)
                    Text(stock.price?.let { "$it 원" } ?: "시세 미제공")
                }
                heart(stock.code)
            }
        }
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
