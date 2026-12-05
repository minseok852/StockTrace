package com.example.stocktrace.account

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

class MyServiceGuideDeviceTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val titles = listOf("서비스 소개", "자주 묻는 질문 (FAQ)", "데이터 출처", "이용약관", "개인정보처리방침", "오픈소스 라이선스")

    private fun capture(name: String) {
        ui.waitForIdle()
        instrumentation.uiAutomation.waitForIdle(400, 5000)
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(context.filesDir, "my-qa-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally { bitmap.recycle() }
    }

    @Test fun everyGuideShowsItsFullTextAndRestoresMy() {
        val layout = InstrumentationRegistry.getArguments().getString("myQa")
        assumeTrue(layout in setOf("normal", "narrow"))
        // The QA build omits google-services.json. Seed only the isolated Firebase Auth emulator.
        require(FirebaseApp.getApps(context).none { it.name == FirebaseApp.DEFAULT_APP_NAME })
        val options = FirebaseOptions.Builder().setProjectId("demo-stocktrace")
            .setApplicationId("1:123456:android:demo").setApiKey("emulator-only-key").build()
        val app = FirebaseApp.initializeApp(context, options)
        val auth = FirebaseAuth.getInstance(app)
        auth.useEmulator("127.0.0.1", 19099)
        com.google.firebase.firestore.FirebaseFirestore.getInstance(app).useEmulator("127.0.0.1", 18781)
        auth.signOut()
        val launch = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(launch).use { activity ->
            ui.onNodeWithText("마이").performClick().assertIsSelected()
            ui.onNodeWithText("로그인해 주세요").assertIsDisplayed()
            val login = ui.onNodeWithText("Google 계정으로 로그인").assertIsEnabled().getUnclippedBoundsInRoot()
            assertTrue((login.bottom - login.top).value >= 48)
            capture("$layout-guest")
            assertEquals(titles, ServiceGuide.entries.map { it.title })
            val leadingEdges = titles.map { ui.onNodeWithText(it).getUnclippedBoundsInRoot().top }
            assertEquals(leadingEdges.sorted(), leadingEdges)
            for ((i, guide) in ServiceGuide.entries.withIndex()) {
                ui.onNodeWithText(guide.title).performScrollTo().performClick()
                ui.onNodeWithText("마이").assertDoesNotExist()
                ui.onNodeWithText(guide.sections.firstOrNull()?.first ?: "라이브러리").assertIsDisplayed()
                capture("$layout-guide-$i")
                for ((heading, body) in guide.sections) {
                    ui.onNodeWithText(heading).performScrollTo().assertIsDisplayed()
                    ui.onNodeWithText(body).performScrollTo().assertIsDisplayed()
                }
                if (guide == ServiceGuide.FAQ) {
                    ui.onNodeWithText("기업의 공시는 어디에서 확인하나요?").performScrollTo().assertIsDisplayed()
                    ui.onNodeWithText("이 기업에 등록된 공시가 없어요.", substring = true).performScrollTo().assertIsDisplayed()
                }
                if (guide == ServiceGuide.SOURCES) {
                    ui.onNodeWithText("많이 본 종목", substring = true).performScrollTo().assertIsDisplayed()
                    ui.onNodeWithText("서로 다른 로그인 계정 수", substring = true).assertIsDisplayed()
                }
                if (guide == ServiceGuide.PRIVACY) {
                    ui.onNodeWithText("종목 상세 조회 기록").performScrollTo().assertIsDisplayed()
                    ui.onNodeWithText("마지막 조회 시각", substring = true).performScrollTo().assertIsDisplayed()
                }
                if (guide == ServiceGuide.LICENSES) {
                    val notices = (libraryLicenses + fontLicenses).map { it.id to it.document } +
                        ("trademark" to LicenseDocument.TRADEMARK)
                    for ((index, entry) in notices.withIndex()) {
                        val (id, document) = entry
                        val row = ui.onNodeWithTag("license-row-$id").performScrollTo().assertHasClickAction()
                        val before = row.getUnclippedBoundsInRoot().top
                        row.performClick()
                        ui.onNodeWithText(document.title).assertIsDisplayed()
                        val originals = document.files.map { file ->
                            context.assets.open("licenses/$file").bufferedReader().use { it.readText() }
                        }
                        val paragraphs = originals.flatMap(::noticeParagraphs)
                        fun words(text: String) = text.trim().replace(Regex("\\s+"), " ")
                        assertEquals(words(originals.joinToString(" ")), words(paragraphs.joinToString(" ")))
                        ui.waitUntil(10000) { ui.onAllNodesWithTag("license-paragraph-0").fetchSemanticsNodes().isNotEmpty() }
                        val reader = ui.onNodeWithTag("license-reader")
                        val mustRead = if (paragraphs.size <= 100) paragraphs.indices.toList() else
                            listOf(0, noticeParagraphs(originals.first()).size, paragraphs.size / 2, paragraphs.lastIndex)
                        for (paragraphIndex in mustRead) {
                            val tag = "license-paragraph-$paragraphIndex"
                            if (ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()) reader.performScrollToIndex(paragraphIndex + 1)
                            ui.onNodeWithTag(tag).assertTextEquals(paragraphs[paragraphIndex])
                        }
                        reader.performScrollToIndex(paragraphs.size)
                        ui.onNodeWithTag("license-paragraph-${paragraphs.lastIndex}").assertIsDisplayed()
                        if (index % 2 == 0) ui.onNodeWithContentDescription("뒤로가기").performClick()
                        else activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                        assertEquals(before, row.assertIsDisplayed().getUnclippedBoundsInRoot().top)
                    }
                }
                if (i % 2 == 0) ui.onNodeWithContentDescription("뒤로가기").performClick()
                else activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                ui.onNodeWithText("마이").assertIsSelected()
            }
            val unique = UUID.randomUUID().toString()
            val email = "qa-" + unique.take(8) + "@qa.test"
            val account = Tasks.await(auth.createUserWithEmailAndPassword(email, unique), 30, TimeUnit.SECONDS).user!!
            Tasks.await(account.updateProfile(UserProfileChangeRequest.Builder().setDisplayName("QA 사용자").build()), 15, TimeUnit.SECONDS)
            auth.signOut()
            Tasks.await(auth.signInWithEmailAndPassword(email, unique), 30, TimeUnit.SECONDS)
            ui.waitUntil(12000) { ui.onAllNodesWithText(email).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("QA 사용자").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Google 계정").assertIsDisplayed()
            ui.onNodeWithText("내 정보").performScrollTo().assertIsDisplayed()
            capture("$layout-member")
            for ((i, guide) in ServiceGuide.entries.withIndex()) {
                ui.onNodeWithText(guide.title).performScrollTo().performClick()
                if (guide == ServiceGuide.LICENSES) ui.onNodeWithTag("license-row-trademark").performScrollTo().assertIsDisplayed()
                else ui.onNodeWithText(guide.sections.last().second).performScrollTo().assertIsDisplayed()
                if (i % 2 == 0) activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                else ui.onNodeWithContentDescription("뒤로가기").performClick()
                ui.onNodeWithText("마이").assertIsSelected()
            }
            ui.onNodeWithText(email).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("로그아웃").performClick()
            ui.onNodeWithText("로그인해 주세요").assertIsDisplayed()
            ui.onNodeWithText(email).assertDoesNotExist()
        }
    }
}
