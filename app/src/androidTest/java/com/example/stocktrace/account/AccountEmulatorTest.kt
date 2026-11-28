package com.example.stocktrace.account

import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Requires the demo Auth/Firestore emulators and a stocks/005930 emulator fixture. */
class AccountEmulatorTest {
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
        fun login() = Tasks.await(auth.signInAnonymously(), 60, TimeUnit.SECONDS).user!!.uid
        fun save(uid: String, present: Boolean): Boolean {
            val results = ArrayBlockingQueue<Boolean>(1)
            store.save(uid, "005930", present) { results.offer(it) }
            return checkNotNull(results.poll(60, TimeUnit.SECONDS)) { "Firestore write did not finish" }
        }
        fun read(uid: String) = Tasks.await(
            db.document("users/$uid/favorites/005930").get(Source.SERVER), 20, TimeUnit.SECONDS
        )
        try {
            val a = login()
            assertTrue(save(a, true))
            val created = read(a).getTimestamp("createdAt")
            assertNotNull(created)
            assertTrue(save(a, true))
            assertEquals(created, read(a).getTimestamp("createdAt"))
            auth.signOut()
            val b = login()
            assertNotEquals(a, b)
            assertFalse(save(a, false))
            assertTrue(save(b, true))
            assertTrue(read(b).exists())
            assertTrue(save(b, false))
            assertFalse(read(b).exists())
        } finally {
            auth.signOut()
            Tasks.await(db.terminate(), 20, TimeUnit.SECONDS)
            app.delete()
        }
    }
}
