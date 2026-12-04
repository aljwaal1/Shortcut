package com.explapp.shortcut.tools

import org.junit.Assert.*
import org.junit.Test

class BankReconciliationTest {
    @Test fun exactDecimalAndArabicDigitsMatchWithoutRounding() {
        val bank = BankReconciliation.parse("date,amount,reference\n٢٠٢٦-١٢-٠١,١٢٫٣٠,INV-1\n2026-12-01,0.30000000000000001,B")
        val ledger = BankReconciliation.parse("2026-12-01,12.3,inv-1\n2026-12-01,0.3,B")
        val result = BankReconciliation.match(bank, ledger)
        assertEquals(1, result.matches.size)
        assertEquals(1, result.bankOnly.size)
        assertEquals(1, result.ledgerOnly.size)
    }

    @Test fun duplicatesNeverPairByOrderOrLeftoverElimination() {
        val bank = BankReconciliation.parse("2026-12-01,10,A\n2026-12-01,10")
        val ledger = BankReconciliation.parse("2026-12-01,10\n2026-12-01,10,A")
        val result = BankReconciliation.match(bank, ledger)
        assertEquals("A", result.matches.single().bank.reference)
        assertEquals(1, result.review.single().bank.size)
        assertEquals(1, result.review.single().ledger.size)
    }

    @Test fun conflictingReferencesNeedReviewAndDifferentDaysStayUnmatched() {
        val bank = BankReconciliation.parse("2026-12-01,-72,AB\n2026-12-03,14")
        val ledger = BankReconciliation.parse("2026-12-01,-72,AC\n2026-12-04,14")
        val result = BankReconciliation.match(bank, ledger)
        assertEquals(0, result.matches.size)
        assertEquals(1, result.review.size)
        assertEquals(1, result.bankOnly.size)
        assertEquals(1, result.ledgerOnly.size)
    }

    @Test fun readsBomTabAndQuotedReferencesAndReportsMalformedRows() {
        val records = BankReconciliation.parse("\uFEFFالتاريخ\tالمبلغ\tالمرجع\r\n2026-12-01\t-10.00\t\"شركة, \"\"الشرق\"\"\"")
        assertEquals("شركة, \"الشرق\"", records.single().reference)
        val invalid = runCatching { BankReconciliation.parse("date,amount\n2026-02-31,10") }.exceptionOrNull() as BankReconciliation.CsvError
        assertEquals(2, invalid.line)
    }

    @Test fun reportDocumentsUnmatchedRecordsAndNeutralizesSpreadsheetFormulas() {
        val result = BankReconciliation.match(
            BankReconciliation.parse("2026-12-01,10,\"=HYPERLINK(1)\""), emptyList()
        )
        val report = BankReconciliation.report(result)
        assertTrue(report.contains("bank_only"))
        assertTrue(report.contains("20" + "26-12-01"))
        assertTrue(report.contains("'=HYPERLINK(1)"))
    }
}
