package com.explapp.shortcut.tools

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.explapp.shortcut.ui.ShortcutTheme
import java.io.InputStreamReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BankReconciliationActivity : ComponentActivity() {
    private val ar get() = resources.configuration.locales[0].language == "ar"
    private val model by lazy { ViewModelProvider(this)[BankReconciliationModel::class.java] }
    private val chooseBank = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) load(uri, true)
    }
    private val chooseLedger = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) load(uri, false)
    }
    private val saveReport = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val result = model.result
        if (uri != null && result != null) runWork("Could not save report.", "تعذّر حفظ التقرير.") {
            withContext(Dispatchers.IO) {
                val stream = requireNotNull(contentResolver.openOutputStream(uri, "wt"))
                stream.bufferedWriter(Charsets.UTF_8).use { it.write(BankReconciliation.report(result)) }
            }
            model.savedUri = uri
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ShortcutTheme { Content() } }
    }

    private fun local(en: String, arabic: String) = if (ar) arabic else en

    private fun runWork(errorEn: String, errorAr: String, task: suspend () -> Unit) {
        if (model.busy) return
        model.busy = true
        model.error = null
        lifecycleScope.launch {
            try {
                task()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                model.error = local(errorEn, errorAr)
            } finally {
                model.busy = false
            }
        }
    }

    private fun load(uri: Uri, bank: Boolean) = runWork(
        "Could not read the file. Choose a UTF-8 CSV or TSV.", "تعذّرت قراءة الملف. اختر CSV أو TSV بترميز UTF-8.",
    ) {
        val text = withContext(Dispatchers.IO) {
            val stream = requireNotNull(contentResolver.openInputStream(uri))
            InputStreamReader(stream, Charsets.UTF_8.newDecoder()).buffered().use { reader ->
                val chars = CharArray(4096)
                val output = StringBuilder()
                while (true) {
                    val n = reader.read(chars)
                    if (n < 0) break
                    if (output.length + n > BankReconciliation.maxChars) return@use null
                    output.append(chars, 0, n)
                }
                output.toString()
            }
        }
        if (text == null) {
            model.error = local("File is too large. Split it before importing.", "الملف كبير. قسّمه قبل الاستيراد.")
        } else {
            model.setInput(bank, text)
        }
    }

    private fun parseError(e: BankReconciliation.CsvError, bank: Boolean): String {
        val side = if (bank) local("Bank", "كشف البنك") else local("Ledger", "دفتر الحسابات")
        val problem = when (e.problem) {
            BankReconciliation.Problem.TOO_LARGE -> local("Too many rows or characters.", "عدد الصفوف أو الأحرف يتجاوز الحد.")
            BankReconciliation.Problem.NO_ROWS -> local("Add at least one transaction.", "أضف حركة واحدة على الأقل.")
            BankReconciliation.Problem.INVALID_ROW -> local("Expected date, amount and optional reference.", "يلزم تاريخ ومبلغ، والمرجع اختياري.")
            BankReconciliation.Problem.INVALID_DATE -> local("Use a valid YYYY-MM-DD date.", "أدخل تاريخًا صحيحًا بصيغة YYYY-MM-DD.")
            BankReconciliation.Problem.INVALID_AMOUNT -> local("Use a signed decimal without a thousands separator.", "أدخل مبلغًا عشريًا بإشارته دون فاصل آلاف.")
        }
        val line = if (e.line > 0) local(" (line ${e.line})", " (السطر ${e.line})") else ""
        return "$side$line: $problem"
    }

    private fun reconcile() = runWork("Could not reconcile the records.", "تعذّرت مطابقة السجلات.") {
        model.result = null
        model.savedUri = null
        val bankText = model.bank
        val ledgerText = model.ledger
        val (result, problem) = withContext(Dispatchers.Default) {
            val bank = try {
                BankReconciliation.parse(bankText)
            } catch (e: BankReconciliation.CsvError) {
                return@withContext null to parseError(e, true)
            }
            val ledger = try {
                BankReconciliation.parse(ledgerText)
            } catch (e: BankReconciliation.CsvError) {
                return@withContext null to parseError(e, false)
            }
            BankReconciliation.match(bank, ledger) to null
        }
        model.result = result
        model.error = problem
    }

    @Composable
    private fun Content() {
        Scaffold { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedButton(onClick = { finish() }) { Text(local("Back", "رجوع")) }
                Text(local("Bank reconciliation", "المطابقة البنكية"), style = MaterialTheme.typography.headlineSmall)
                Text(local(
                    "Compare two sets of transactions on this device. A suggested match requires the same date and exact signed amount. Nothing changes in the source files.",
                    "قارن مجموعتين من الحركات على جهازك. يتطلب التطابق المقترح نفس التاريخ ونفس المبلغ بإشارته. لا تُعدّل الملفات الأصلية.",
                ))
                Text(local(
                    "Paste or select UTF-8 CSV/TSV: date,amount,reference (optional). Use the same currency and sign convention in both sources, e.g. 2026-12-01,-125.50,INV-1. Maximum 2,000 rows per source.",
                    "الصق أو اختر ملف CSV/TSV بترميز UTF-8: التاريخ والمبلغ ثم المرجع الاختياري. استخدم عملة واحدة واتجاه الإشارة نفسه في الطرفين، مثل 2026-12-01,-125.50,INV-1. الحد 2000 صف لكل مصدر.",
                ), style = MaterialTheme.typography.bodyMedium)
                SourceField(true)
                SourceField(false)
                Button(
                    onClick = { reconcile() },
                    enabled = !model.busy && model.bank.isNotBlank() && model.ledger.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("bank_reconcile_run"),
                ) { Text(local("Compare transactions", "طابق الحركات")) }
                if (model.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(local("Processing…", "جارٍ العمل…"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                model.error?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                }
                model.result?.let { ResultCard(it) }
            }
        }
    }

    @Composable
    private fun SourceField(bank: Boolean) {
        val value = if (bank) model.bank else model.ledger
        val label = if (bank) local("Bank statement", "كشف البنك") else local("Accounting ledger", "دفتر الحسابات")
        OutlinedTextField(
            value = value,
            onValueChange = { proposed ->
                if (proposed.length <= BankReconciliation.maxChars) model.setInput(bank, proposed)
                else model.error = local("Input is too large.", "النص يتجاوز الحد.")
            },
            modifier = Modifier.fillMaxWidth().testTag(if (bank) "bank_reconcile_bank" else "bank_reconcile_ledger"),
            label = { Text(label) },
            enabled = !model.busy,
            minLines = 2,
            maxLines = 4,
        )
        OutlinedButton(onClick = {
            val types = arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")
            if (bank) chooseBank.launch(types) else chooseLedger.launch(types)
        }, enabled = !model.busy) {
            Text(if (bank) local("Select bank CSV/TSV", "اختر ملف كشف البنك") else local("Select ledger CSV/TSV", "اختر ملف دفتر الحسابات"))
        }
    }

    @Composable
    private fun ResultCard(result: BankReconciliation.Result) {
        Card(Modifier.fillMaxWidth().testTag("bank_reconcile_result")) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(local("Reconciliation report", "تقرير المطابقة"), style = MaterialTheme.typography.titleLarge)
                Text(local(
                    "Suggested matches: ${result.matches.size}. Bank only: ${result.bankOnly.size}. Ledger only: ${result.ledgerOnly.size}. Review groups: ${result.review.size}.",
                    "المطابقات المقترحة: ${result.matches.size}. في البنك فقط: ${result.bankOnly.size}. في الدفتر فقط: ${result.ledgerOnly.size}. مجموعات للمراجعة: ${result.review.size}.",
                ), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Text(local(
                    "Conflicting or duplicate transactions are never paired by order; review them before posting any adjustment.",
                    "لا تُطابق الحركات المتعارضة أو المكرّرة حسب ترتيبها. راجعها قبل إثبات أي تسوية.",
                ), style = MaterialTheme.typography.bodyMedium)
                val preview = result.review.mapNotNull { it.bank.firstOrNull() }.take(3)
                for (entry in preview) Text(local(
                    "Review: ${entry.date} / ${entry.amount.toPlainString()}",
                    "للمراجعة: ${entry.date} / ${entry.amount.toPlainString()}",
                ))
                Button(onClick = { saveReport.launch("Shortcut-bank-reconciliation.csv") }, enabled = !model.busy) {
                    Text(local("Save full CSV report", "احفظ تقرير CSV الكامل"))
                }
                model.savedUri?.let { uri ->
                    Text(local("Report saved.", "تم حفظ التقرير."), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    OutlinedButton(onClick = { ToolResultActions.open(this@BankReconciliationActivity, uri, "text/csv") }) {
                        Text(local("Open report", "افتح التقرير"))
                    }
                    OutlinedButton(onClick = { ToolResultActions.share(this@BankReconciliationActivity, listOf(uri), "text/csv") }) {
                        Text(local("Share report", "شارك التقرير"))
                    }
                }
            }
        }
    }
}

internal class BankReconciliationModel : ViewModel() {
    var bank by mutableStateOf("")
        private set
    var ledger by mutableStateOf("")
        private set
    var result by mutableStateOf<BankReconciliation.Result?>(null)
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    var savedUri by mutableStateOf<Uri?>(null)

    fun setInput(forBank: Boolean, value: String) {
        if (forBank) bank = value else ledger = value
        result = null
        savedUri = null
        error = null
    }
}
