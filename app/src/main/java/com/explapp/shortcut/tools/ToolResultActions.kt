package com.explapp.shortcut.tools

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

object ToolResultActions {
    fun show(activity: Activity, outputs: List<Uri>, mime: String) {
        if (outputs.isEmpty()) {
            Toast.makeText(activity, local(activity, "No output was created", "لم يتم إنشاء ملف ناتج"), Toast.LENGTH_LONG).show()
            activity.finish()
            return
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(local(activity, "Operation complete", "اكتملت العملية"))
            .setMessage(local(activity,
                if (outputs.size == 1) "One output file is ready." else "${outputs.size} files are ready.",
                if (outputs.size == 1) "الملف الناتج جاهز." else "الملفات الناتجة جاهزة (${outputs.size}).",
            ))
            .setPositiveButton(local(activity, "Share", "مشاركة"), null)
            .setNeutralButton(local(activity, "Open", "فتح"), null)
            .setNegativeButton(local(activity, "Done", "تم")) { _, _ -> activity.finish() }
            .setOnCancelListener { activity.finish() }
            .create()
        dialog.setOnShowListener {
            // Keep the result available when the viewer/chooser closes or cannot open the file.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                share(activity, outputs, mime)
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                choose(activity, outputs, local(activity, "Choose a file to open", "اختر ملفًا لفتحه")) {
                    open(activity, it, mime)
                }
            }
        }
        dialog.show()
    }

    fun openOne(activity: Activity, outputs: List<Uri>) {
        choose(activity, outputs, local(activity, "Choose a file to open", "اختر ملفًا لفتحه")) {
            open(activity, it, mimeFor(activity, it))
        }
    }

    fun shareOne(activity: Activity, outputs: List<Uri>) {
        choose(activity, outputs, local(activity, "Choose a file to share", "اختر ملفًا لمشاركته")) {
            share(activity, listOf(it), mimeFor(activity, it))
        }
    }

    private fun choose(activity: Activity, outputs: List<Uri>, title: String, onPick: (Uri) -> Unit) {
        if (outputs.size == 1) {
            onPick(outputs.single())
        } else if (outputs.isNotEmpty()) {
            val names = outputs.mapIndexed { index, uri ->
                if (uri.scheme == "file") uri.lastPathSegment ?: "${index + 1}" else {
                    runCatching {
                        activity.contentResolver.query(
                            uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null,
                        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    }.getOrNull() ?: uri.lastPathSegment ?: "${index + 1}"
                }
            }
            val duplicateNames = names.groupingBy { it }.eachCount()
            val labels = names.mapIndexed { index, name ->
                if (duplicateNames[name] == 1) name else {
                    // Show the relative parent for files with the same base name in different folders.
                    val parent = outputs[index].pathSegments.dropLast(1).takeLast(2).joinToString("/")
                    "$name  •  $parent"
                }
            }
            AlertDialog.Builder(activity)
                .setTitle(title)
                .setItems(labels.toTypedArray()) { _, index -> onPick(outputs[index]) }
                .setNegativeButton(local(activity, "Cancel", "إلغاء"), null)
                .show()
        }
    }

    private fun mimeFor(activity: Activity, uri: Uri): String {
        val content = deliverableUri(activity, uri) ?: return "application/octet-stream"
        return runCatching { activity.contentResolver.getType(content) }.getOrNull()
            ?: "application/octet-stream"
    }

    fun share(activity: Activity, outputs: List<Uri>, mime: String) {
        val uris = outputs.mapNotNull { deliverableUri(activity, it) }
        if (uris.isEmpty() || uris.size != outputs.size) {
            Toast.makeText(activity, local(activity, "Could not share the generated file", "تعذر مشاركة الملف الناتج"), Toast.LENGTH_LONG).show()
            return
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uris.first())
                clipData = ClipData.newRawUri("Shortcut output", uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                clipData = ClipData.newRawUri("Shortcut output", uris.first()).also { clip ->
                    uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                }
            }
        }.apply { addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }

        runCatching {
            activity.startActivity(Intent.createChooser(intent, local(activity, "Share result", "مشاركة النتيجة")))
        }.onFailure {
            Toast.makeText(activity, local(activity, "No app can share this file", "لا يوجد تطبيق لمشاركة هذا الملف"), Toast.LENGTH_LONG).show()
        }
    }

    fun open(activity: Activity, output: Uri, mime: String) {
        val uri = deliverableUri(activity, output)
        if (uri == null) {
            Toast.makeText(activity, local(activity, "Could not open the generated file", "تعذر فتح الملف الناتج"), Toast.LENGTH_LONG).show()
            return
        }
        runCatching {
            activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri("Shortcut output", uri)
            })
        }.onFailure {
            Toast.makeText(activity, local(activity, "No app can open this file", "لا يوجد تطبيق لفتح هذا الملف"), Toast.LENGTH_LONG).show()
        }
    }

    private fun deliverableUri(activity: Activity, uri: Uri): Uri? = when (OutputUriPolicy.deliveryFor(uri.scheme)) {
        OutputUriDelivery.DIRECT_CONTENT -> uri
        OutputUriDelivery.FILE_PROVIDER -> {
            val path = uri.path ?: return null
            runCatching {
                FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", File(path))
            }.getOrNull()
        }
        OutputUriDelivery.UNSUPPORTED -> null
    }

    private fun local(activity: Activity, en: String, ar: String): String =
        if (activity.resources.configuration.locales[0].language == "ar") ar else en
}
