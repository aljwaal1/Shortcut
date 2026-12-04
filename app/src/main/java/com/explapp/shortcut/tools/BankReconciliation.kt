package com.explapp.shortcut.tools

import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale

internal object BankReconciliation {
    const val maxChars = 160_000
    const val maxRows = 2_000

    data class Entry(val date: LocalDate, val amount: BigDecimal, val reference: String)
    data class Match(val bank: Entry, val ledger: Entry)
    data class Review(val bank: List<Entry>, val ledger: List<Entry>)
    data class Result(
        val matches: List<Match>,
        val review: List<Review>,
        val bankOnly: List<Entry>,
        val ledgerOnly: List<Entry>,
    )
    enum class Problem { TOO_LARGE, NO_ROWS, INVALID_ROW, INVALID_DATE, INVALID_AMOUNT }
    class CsvError(val problem: Problem, val line: Int = 0) : IllegalArgumentException(problem.name)

    private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    private val amountPattern = Regex("[+-]?[0-9]{1,25}(?:[.][0-9]{1,18})?")

    fun parse(text: String): List<Entry> {
        if (text.length > maxChars) throw CsvError(Problem.TOO_LARGE)
        val lines = text.removePrefix("\uFEFF").lineSequence().withIndex().filter { it.value.isNotBlank() }.toList()
        if (lines.isEmpty()) throw CsvError(Problem.NO_ROWS)
        val delimiter = if ('\t' in lines.first().value) '\t' else ','
        var headerSeen = false
        val entries = mutableListOf<Entry>()
        for ((index, line) in lines) {
            val row = fields(line, delimiter, index + 1)
            if (index == lines.first().index && row.size in 2..3 &&
                row[0].lowercase(Locale.ROOT) in setOf("date", "التاريخ", "تاريخ") &&
                row[1].lowercase(Locale.ROOT) in setOf("amount", "المبلغ", "مبلغ")) {
                headerSeen = true
                continue
            }
            if (entries.size >= maxRows) throw CsvError(Problem.TOO_LARGE, index + 1)
            if (row.size !in 2..3 || row.getOrNull(2).orEmpty().length > 160) {
                throw CsvError(Problem.INVALID_ROW, index + 1)
            }
            val date = digits(row[0]).let { raw ->
                if (!datePattern.matches(raw)) null else runCatching { LocalDate.parse(raw) }.getOrNull()
            } ?: throw CsvError(Problem.INVALID_DATE, index + 1)
            val amount = digits(row[1]).replace('٫', '.').replace('−', '-')
            if (!amountPattern.matches(amount)) throw CsvError(Problem.INVALID_AMOUNT, index + 1)
            entries += Entry(date, amount.toBigDecimal(), row.getOrNull(2).orEmpty())
        }
        if (entries.isEmpty()) throw CsvError(Problem.NO_ROWS, if (headerSeen) lines.first().index + 1 else 0)
        return entries
    }

    private fun digits(s: String) = s.map {
        when (it) {
            in '٠'..'٩' -> '0' + (it - '٠')
            in '۰'..'۹' -> '0' + (it - '۰')
            else -> it
        }
    }.joinToString("")

    private fun fields(line: String, separator: Char, lineNumber: Int): List<String> {
        val result = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var afterQuote = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' -> {
                    if (line.getOrNull(i + 1) == '"') { field.append('"'); i++ }
                    else { quoted = false; afterQuote = true }
                }
                quoted -> field.append(c)
                c == separator -> {
                    result += field.toString().trim()
                    field.clear()
                    afterQuote = false
                }
                afterQuote && c == ' ' -> Unit
                afterQuote -> throw CsvError(Problem.INVALID_ROW, lineNumber)
                c == '"' && field.all { it == ' ' } -> { field.clear(); quoted = true }
                c == '"' -> throw CsvError(Problem.INVALID_ROW, lineNumber)
                else -> field.append(c)
            }
            i++
        }
        if (quoted) throw CsvError(Problem.INVALID_ROW, lineNumber)
        result += field.toString().trim()
        return result
    }

    private fun Entry.key() = date to amount.stripTrailingZeros()
    private fun Entry.referenceKey() = digits(reference).lowercase(Locale.ROOT)

    fun match(bank: List<Entry>, ledger: List<Entry>): Result {
        val a = bank.groupBy { it.key() }
        val b = ledger.groupBy { it.key() }
        val matched = mutableListOf<Match>()
        val review = mutableListOf<Review>()
        val bankOnly = mutableListOf<Entry>()
        val ledgerOnly = mutableListOf<Entry>()
        for (key in a.keys + b.keys) {
            val left = a[key].orEmpty()
            val right = b[key].orEmpty()
            if (left.isEmpty()) { ledgerOnly += right; continue }
            if (right.isEmpty()) { bankOnly += left; continue }
            if (left.size == 1 && right.size == 1) {
                val x = left.single()
                val y = right.single()
                val xRef = x.referenceKey()
                val yRef = y.referenceKey()
                if (xRef.isEmpty() || yRef.isEmpty() || xRef == yRef) matched += Match(x, y)
                else review += Review(left, right)
                continue
            }

            val refsLeft = left.withIndex().groupBy { it.value.referenceKey() }
            val refsRight = right.withIndex().groupBy { it.value.referenceKey() }
            val usedLeft = mutableSetOf<Int>()
            val usedRight = mutableSetOf<Int>()
            for ((ref, xs) in refsLeft) {
                val ys = refsRight[ref].orEmpty()
                if (ref.isNotEmpty() && xs.size == 1 && ys.size == 1) {
                    val x = xs.single()
                    val y = ys.single()
                    usedLeft += x.index
                    usedRight += y.index
                    matched += Match(x.value, y.value)
                }
            }

            val unpairedLeft = left.filterIndexed { i, _ -> i !in usedLeft }
            val unpairedRight = right.filterIndexed { i, _ -> i !in usedRight }
            when {
                unpairedLeft.isEmpty() -> ledgerOnly += unpairedRight
                unpairedRight.isEmpty() -> bankOnly += unpairedLeft
                else -> review += Review(unpairedLeft, unpairedRight)
            }
        }
        return Result(matched, review, bankOnly, ledgerOnly)
    }

    fun report(result: Result): String = buildString {
        append("\uFEFFstatus,date,amount,bank_reference,ledger_reference,review_group\r\n")
        fun row(status: String, entry: Entry, bankRef: String, ledgerRef: String, group: String = "") {
            append(listOf(status, entry.date.toString(), entry.amount.toPlainString(), refCsv(bankRef), refCsv(ledgerRef), group)
                .joinToString(","))
            append("\r\n")
        }
        result.matches.forEach { row("matched", it.bank, it.bank.reference, it.ledger.reference) }
        result.bankOnly.forEach { row("bank_only", it, it.reference, "") }
        result.ledgerOnly.forEach { row("ledger_only", it, "", it.reference) }
        result.review.forEachIndexed { index, group ->
            val n = (index + 1).toString()
            group.bank.forEach { row("review_bank", it, it.reference, "", n) }
            group.ledger.forEach { row("review_ledger", it, "", it.reference, n) }
        }
    }

    private fun refCsv(text: String): String {
        val protected = if (text.firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r', '\n')) "'$text" else text
        return "\"${protected.replace("\"", "\"\"")}\""
    }
}
