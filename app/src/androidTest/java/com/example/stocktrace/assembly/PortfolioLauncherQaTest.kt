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
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test
import java.io.File

class PortfolioLauncherQaTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val arguments get() = InstrumentationRegistry.getArguments()
    private val context get() = instrumentation.targetContext

    private fun waitFor(match: SemanticsMatcher) {
        ui.waitUntil(20000) { ui.onAllNodes(match).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun screen(key: String) {
        ui.waitForIdle()
        val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(context.filesDir, "portfolio-$key.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }

    private fun describe(node: SemanticsNode, result: JSONArray, ancestors: List<String> = emptyList()) {
        val cfg = node.config
        val texts = cfg.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        val desc = cfg.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        val tag = cfg.getOrNull(SemanticsProperties.TestTag)
        if (texts.isNotEmpty() || desc.isNotEmpty() || tag != null) {
            val b = node.boundsInRoot
            result.put(JSONObject().put("text", JSONArray(texts)).put("description", JSONArray(desc))
                .put("ancestors", JSONArray(ancestors)).put("tag", tag).put("selected", cfg.getOrNull(SemanticsProperties.Selected))
                .put("bounds", JSONArray(listOf(b.left, b.top, b.right, b.bottom))))
        }
        node.children.forEach { describe(it, result, if (tag == null) ancestors else ancestors + tag) }
    }

    @Test fun normalLauncherPortfolioAndReturn() {
        val key = arguments.getString("portfolioQa")
        assumeNotNull(key)
        val name = requireNotNull(arguments.getString("memberName"))
        val year = requireNotNull(arguments.getString("year"))
        val member = "assembly-member-" + requireNotNull(arguments.getString("memberId"))
        val list = ui.onNode(hasScrollToIndexAction())
        val evidence = JSONObject()
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(intent).use {
            ui.onNode(hasText("주식 추적") and isSelectable()).performClick()
            ui.onNode(hasText("국회의원") and isSelectable()).performClick()
            waitFor(hasText("${year}년"))
            ui.onNodeWithText("${year}년").performClick()
            ui.onNodeWithTag("assembly-search-open").performClick()
            val input = ui.onNodeWithTag("assembly-search-input")
            input.performTextInput(name)
            input.performImeAction()
            waitFor(hasTestTag(member))
            val row = ui.onNodeWithTag(member)
            val anchor = row.getUnclippedBoundsInRoot()
            row.performClick()
            waitFor(hasText("$name 의원"))
            val filters = listOf("all" to "전체", "self" to "의원", "family" to "배우자 및 자녀")
            for ((filter, label) in filters) {
                list.performScrollToIndex(0)
                val target = hasTestTag("assembly-portfolio-$filter")
                list.performScrollToNode(target)
                ui.onNode(target).assert(hasText(label)).performClick()
                ui.onNode(target).assertIsSelected()
                list.performScrollToIndex(0)
                ui.waitForIdle()
                screen("$key-$filter")
                val views = JSONArray()
                var reachedEnd = false
                for (i in 0 until 48) {
                    if (key == "narrow" && i in 1..2) {
                        screen("$key-$filter-scroll-$i")
                    }
                    val nodes = JSONArray()
                    describe(ui.onRoot(useUnmergedTree = true).fetchSemanticsNode(), nodes)
                    views.put(nodes)
                    val axis = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
                    if (axis.value() >= axis.maxValue() - .01f) {
                        reachedEnd = true
                        break
                    }
                    list.performTouchInput {
                        swipe(center.copy(y=height * .83f), center.copy(y=height * .32f), 450)
                    }
                    ui.waitForIdle()
                }
                assertTrue("End of $filter on $key", reachedEnd)
                evidence.put(filter, views)
                File(context.filesDir, "portfolio-$key.json").writeText(evidence.toString())
            }
            if (key == "three") {
                for (filter in listOf("self", "all", "family", "all")) {
                    list.performScrollToIndex(0)
                    val tab = hasTestTag("assembly-portfolio-$filter")
                    list.performScrollToNode(tab)
                    ui.onNode(tab).performClick().assertIsSelected()
                }
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            waitFor(hasTestTag(member))
            ui.onNodeWithTag("assembly-search-input").assert(hasText(name))
            assertEquals(anchor, ui.onNodeWithTag(member).getUnclippedBoundsInRoot())
        }
    }
}
