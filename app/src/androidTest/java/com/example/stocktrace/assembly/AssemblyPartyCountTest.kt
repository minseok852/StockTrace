package com.example.stocktrace.assembly

import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.stocktrace.MainActivity
import com.example.stocktrace.ui.design.StockTraceTheme
import org.junit.Rule
import org.junit.Test

class AssemblyPartyCountTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun incompleteZeroAndVerifiedCountsExposeTheirPopulationToAccessibility() {
        val year = AssemblyYear(2025, "2024-12-31", "OFFICIAL")
        val party = mutableStateOf(AssemblyParty("p", "정당", 1, 0, null, "PARTIAL"))
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme { PartyMembersRow(year, party.value) {} } }
        }
        val row = ui.onNodeWithTag("assembly-party-members")
        row.assert(hasText("당시 소속이 확인된 정기공개 신고자") and hasText("0명")).assertHasNoClickAction()
        val warning = ui.onNodeWithText("추가로 당시 소속이 확인되면 인원은 달라질 수 있어요.")
        warning.assertIsDisplayed()
        ui.runOnIdle { party.value = party.value.copy(coverage = "UNAVAILABLE") }
        warning.assertIsDisplayed()
        ui.runOnIdle { party.value = party.value.copy(coverage = "COMPLETE") }
        warning.assertDoesNotExist()
        ui.runOnIdle { party.value = party.value.copy(memberCount = 3, stockCount = 1, coverage = "PARTIAL") }
        row.assert(hasText("당시 소속이 확인된 정기공개 신고자") and hasText("3명")).assertHasClickAction()
    }
}
