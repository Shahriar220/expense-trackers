package com.example.expensecalculator.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.Transaction
import java.io.File

object CsvExporter {
    /** Writes the transactions to a CSV file and opens the share sheet (Gmail, Drive, WhatsApp...). */
    fun share(context: Context, book: Book, txs: List<Transaction>, fileLabel: String) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safe = "${book.name}_$fileLabel".replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(dir, "$safe.csv")
        file.bufferedWriter().use { w ->
            w.appendLine("Date,Type,Title,Category,Amount,Currency,Payment method,Paid by,Added by,Note")
            txs.sortedBy { it.date }.forEach { t ->
                w.appendLine(
                    listOf(
                        t.date.toString(), t.type.key, t.title, book.category(t.categoryId).name,
                        t.amount.toString(), book.currency, t.paymentMethod, book.memberName(t.paidBy),
                        t.createdByName, t.note,
                    ).joinToString(",") { esc(it) }
                )
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${book.name} — ${tr("Expenses")} ($fileLabel)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, tr("Export CSV")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun esc(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
}
