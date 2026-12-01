package com.example.stocktrace.account

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.json.JSONObject

/** Requires the demo Auth/Firestore emulators and a stocks/005930 emulator fixture. */
class AccountEmulatorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun twoUsersRegisterRetryAndRemoveThroughAndroidSdk() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("accountEmulators") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val options = FirebaseOptions.Builder().setProjectId("demo-stocktrace")
            .setApplicationId("1:123456:android:demo").setApiKey("emulator-only-key").build()
        val app = FirebaseApp.initializeApp(context, options, UUID.randomUUID().toString())
        val auth = FirebaseAuth.getInstance(app)
        auth.useEmulator("127.0.0.1", 19099)
        val db = FirebaseFirestore.getInstance(app)
        db.useEmulator("127.0.0.1", 18781)
        val store = FirestoreFavorites(db)
        val email = "a-${UUID.randomUUID()}@example.test"
        val password = UUID.randomUUID().toString()
        // The ordinary SDK suite can also run independently of the rankings JVM.
        fun checkRank(expected: Int) {
            val port = args.getString("accountRankingPort")?.toInt() ?: return
            val url = URL("http://127.0.0.1:$port/api/v1/stocks/rankings?sort=MOST_FAVORITED")
            val request = url.openConnection() as HttpURLConnection
            try {
                request.connectTimeout = 5000
                request.readTimeout = 15000
                assertEquals(200, request.responseCode)
                val items = JSONObject(request.inputStream.bufferedReader().use { it.readText() }).getJSONArray("items")
                if (expected == 0) assertEquals(0, items.length())
                else {
                    assertEquals(1, items.length())
                    val row = items.getJSONObject(0)
                    assertEquals("005930", row.getJSONObject("stock").getString("stockCode"))
                    assertEquals(1, row.getInt("rank"))
                    assertEquals(expected, row.getInt("favoriteCount"))
                }
            } finally {
                request.disconnect()
            }
        }
        fun save(uid: String, present: Boolean): Boolean {
            val results = ArrayBlockingQueue<Boolean>(1)
            store.save(uid, "005930", present) { results.offer(it) }
            return checkNotNull(results.poll(60, TimeUnit.SECONDS)) { "Firestore write did not finish" }
        }
        fun read(uid: String) = Tasks.await(
            db.document("users/$uid/favorites/005930").get(Source.SERVER), 20, TimeUnit.SECONDS
        )
        try {
            val a = Tasks.await(auth.createUserWithEmailAndPassword(email, password), 60, TimeUnit.SECONDS).user!!.uid
            checkRank(0)
            Tasks.await(db.disableNetwork(), 20, TimeUnit.SECONDS)
            val observations = java.util.concurrent.LinkedBlockingQueue<Pair<Set<String>, Boolean>>()
            val stop = store.watch(a, { codes, confirmed -> observations.offer(codes to confirmed) }, {})
            try {
                assertEquals(emptySet<String>() to false, observations.poll(20, TimeUnit.SECONDS))
                compose.runOnUiThread {
                    compose.activity.setContent {
                        AccountScreen(compose.activity, firebase = app,
                            favorites = FavoritesDestination({}, {}, null))
                    }
                }
                compose.onNodeWithText("관심 목록을 불러오는 중입니다.").assertIsDisplayed()
                compose.onNodeWithText("아직 관심 종목이 없어요").assertDoesNotExist()
                Tasks.await(db.enableNetwork(), 20, TimeUnit.SECONDS)
                // Both snapshots contain zero documents. Only the second was confirmed by the server.
                assertEquals(emptySet<String>() to true, observations.poll(20, TimeUnit.SECONDS))
                compose.waitUntil(10000) {
                    compose.onAllNodes(androidx.compose.ui.test.hasText("아직 관심 종목이 없어요"))
                        .fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("아직 관심 종목이 없어요").assertIsDisplayed()
            } finally {
                stop()
                compose.runOnUiThread { compose.activity.setContent { } }
            }
            compose.runOnUiThread {
                compose.activity.setContent {
                    AccountScreen(compose.activity, firebase = app) { heart -> heart("005930") }
                }
            }
            compose.waitUntil(10000) {
                compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("005930 관심 등록") and androidx.compose.ui.test.isEnabled())
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("005930 관심 등록").performClick()
            compose.waitUntil(10000) {
                compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("005930 관심 해제")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.runOnUiThread { compose.activity.setContent { } }
            checkRank(1)
            val created = read(a).getTimestamp("createdAt")
            assertNotNull(created)
            assertTrue(save(a, true))
            assertEquals(created, read(a).getTimestamp("createdAt"))
            checkRank(1)
            auth.signOut()
            val b = Tasks.await(auth.signInAnonymously(), 60, TimeUnit.SECONDS).user!!.uid
            assertNotEquals(a, b)
            assertFalse(save(a, false))
            assertTrue(save(b, true))
            assertTrue(read(b).exists())
            checkRank(2)
            assertTrue(save(b, false))
            assertFalse(read(b).exists())
            checkRank(1)
            auth.signOut()
            assertEquals(a, Tasks.await(auth.signInWithEmailAndPassword(email, password), 60, TimeUnit.SECONDS).user!!.uid)
            assertTrue(save(a, false))
            checkRank(0)
        } finally {
            auth.signOut()
            Tasks.await(db.terminate(), 20, TimeUnit.SECONDS)
            app.delete()
        }
    }
}
