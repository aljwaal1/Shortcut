package com.explapp.shortcut

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.explapp.shortcut.tools.BankReconciliationActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BankReconciliationScreenTest {
    @get:Rule val compose = createAndroidComposeRule<BankReconciliationActivity>()

    @Test fun pastedBankAndLedgerRowsProduceResult() {
        compose.onNodeWithTag("bank_reconcile_bank").performScrollTo().performTextInput("2026-12-01,10,A")
        compose.onNodeWithTag("bank_reconcile_ledger").performScrollTo().performTextInput("2026-12-01,10,A")
        compose.onNodeWithTag("bank_reconcile_run").performScrollTo().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("bank_reconcile_result").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("bank_reconcile_result").performScrollTo().fetchSemanticsNode()
    }
}
