package com.example.stocktrace.assembly

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class ZeroDeclarationLauncherQaTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private val args get() = InstrumentationRegistry.getArguments()
    private val list get() = ui.onNode(hasScrollToIndexAction())
    private val evidence = JSONObject()
    private val key get() = args.getString("zeroCase")!!

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.waitUntil(25000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun texts(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.children.flatMap(::texts)

    private fun capture(label: String, matcher: SemanticsMatcher, screenshot: Boolean = false): List<String> {
        list.performScrollToNode(matcher)
        val values = texts(ui.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode())
        evidence.put(label, JSONArray(values))
        File(ins.targetContext.filesDir, "zero-$key.json").writeText(evidence.toString(2))
        if (screenshot) {
            val image = ins.uiAutomation.takeScreenshot()!!
            File(ins.targetContext.filesDir, "zero-$key-$label.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            image.recycle()
        }
        return values
    }

    private fun stock(id: String) = hasTestTag("assembly-portfolio-stock-$id")
    private fun captureComparisons() {
        val cards = mutableMapOf<String, MutableSet<List<String>>>()
        fun collect(node: SemanticsNode) {
            val tag = node.config.getOrNull(SemanticsProperties.TestTag)
            if (tag != null && tag.startsWith("assembly-holding-")) {
                cards.getOrPut(tag) { mutableSetOf() }.add(texts(node))
            } else node.children.forEach(::collect)
        }
        list.performScrollToIndex(0)
        for (step in 0..48) {
            collect(ui.onRoot(useUnmergedTree = true).fetchSemanticsNode())
            val axis = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            if (axis.value() >= axis.maxValue() - .01f) break
            check(step < 48)
            list.performTouchInput { swipe(center.copy(y = height * .83f), center.copy(y = height * .32f), 400) }
            ui.waitForIdle()
        }
        evidence.put("comparison-cards", JSONObject(cards))
        File(ins.targetContext.filesDir, "zero-$key.json").writeText(evidence.toString(2))
    }
    private fun select(owner: String) {
        val tab = hasTestTag("assembly-portfolio-$owner")
        list.performScrollToIndex(0)
        list.performScrollToNode(tab)
        ui.onNode(tab).performClick().assertIsSelected()
    }

    @Test fun openCurrentPositionsAndReadTheirComparisons() {
        assumeTrue(args.containsKey("zeroCase"))
        val year = args.getString("year")!!
        val name = args.getString("memberName")!!
        val member = hasTestTag("assembly-member-" + args.getString("memberId"))
        val context = ins.targetContext
        ActivityScenario.launch<MainActivity>(context.packageManager.getLaunchIntentForPackage(context.packageName)!!).use {
            ui.onNode(hasText("주식 추적") and isSelectable()).performClick()
            ui.onNode(hasText("국회의원") and isSelectable()).performClick()
            waitFor(hasText("${year}년"))
            ui.onNodeWithText("${year}년").performClick()
            ui.onNodeWithTag("assembly-search-open").performClick()
            ui.onNodeWithTag("assembly-search-input").performTextInput(name)
            ui.onNodeWithTag("assembly-search-input").performImeAction()
            waitFor(member)
            val anchor = ui.onNode(member).getUnclippedBoundsInRoot()
            ui.onNode(member).performClick()
            waitFor(hasTestTag("assembly-portfolio-all"))
            if (key.startsWith("official") || key == "red") {
                for (filter in listOf("all", "self")) {
                    select(filter)
                    val allCount = if (year == "2026") 14 else 13
                    val count = if (filter == "all") allCount else allCount - 2
                    capture("$filter-count", hasText("보유 종목 ${count}개"))
                    val wk = capture("$filter-wk", stock("WK켈로그"), true)
                    if (year == "2026") assertTrue(wk.toString(), "신고 기준일 미보유" in wk)
                    else assertTrue(wk.toString(), "4.167491주" in wk)
                    capture("$filter-dow", stock("다우"))
                }
                select("family")
                capture("family-count", hasText("보유 종목 2개"))
                select("all")
                if (year == "2026") {
                    val toggle = hasText("직전 신고와 비교 보기")
                    list.performScrollToNode(toggle)
                    ui.onNode(toggle).performClick()
                    capture("known-zero-comparison", hasTestTag("assembly-holding-SELF-214430"), true)
                    captureComparisons()
                }
            } else {
                for (filter in listOf("all","self","family")) {
                    select(filter)
                    val ids = if (filter == "family") listOf("005930","066570","000660")
                        else listOf("005930","066570","000660","005380","990002","990003","990004","990005","990006")
                    capture("$filter-count", hasText("보유 종목 ${ids.size}개"))
                    for (id in ids) capture("$filter-$id", stock(id), id == "005930")
                }
                select("all")
                val toggle = hasText("직전 신고와 비교 보기")
                list.performScrollToNode(toggle)
                ui.onNode(toggle).performClick()
                for (id in listOf("005930","066570","000660","990001","990002","990003","990005","990006")) {
                    capture("comparison-$id", hasTestTag("assembly-holding-SELF-$id"), true)
                }
                capture("previous-only-title", hasTestTag("assembly-previous-only"))
                captureComparisons()
            }
            ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            waitFor(member)
            ui.onNodeWithTag("assembly-search-input").assert(hasText(name))
            assertEquals(anchor, ui.onNode(member).getUnclippedBoundsInRoot())
        }
    }
}
