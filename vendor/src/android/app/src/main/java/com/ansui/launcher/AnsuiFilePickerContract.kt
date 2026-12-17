// SPDX-License-Identifier: GPL-3.0-or-later
package com.ansui.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.result.contract.ActivityResultContract

private fun pickerIntent(context: Context, directory: Boolean, multiple: Boolean,
                         mimeTypes: Array<String> = arrayOf("*/*")): Intent =
    Intent(context, AnsuiEdenActivity::class.java).apply {
        putExtra(AnsuiEdenActivity.EXTRA_INTERNAL_PICKER, true)
        putExtra(AnsuiEdenActivity.EXTRA_PICKER_DIRECTORY, directory)
        putExtra(AnsuiEdenActivity.EXTRA_PICKER_MULTIPLE, multiple)
        putExtra(AnsuiEdenActivity.EXTRA_PICKER_MIME, mimeTypes)
    }

private fun pickerResults(resultCode: Int, intent: Intent?): List<Uri> {
    if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
    intent.getStringArrayListExtra("ansuiPickerUris")?.takeIf { it.isNotEmpty() }?.let {
        return it.map(Uri::parse).distinct()
    }
    intent.getStringExtra("ansuiPickerUri")?.let { return listOf(Uri.parse(it)) }
    val result = mutableListOf<Uri>()
    intent.data?.let(result::add)
    intent.clipData?.let { clip ->
        for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(result::add)
    }
    return result.distinct()
}

/** Routes Eden's document requests through Ansui's inner-screen file browser. */
class AnsuiOpenDocument : ActivityResultContract<Array<String>, Uri?>() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        pickerIntent(context, directory = false, multiple = false, mimeTypes = input)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        pickerResults(resultCode, intent).firstOrNull()
}

class AnsuiOpenMultipleDocuments : ActivityResultContract<Array<String>, List<Uri>>() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        pickerIntent(context, directory = false, multiple = true, mimeTypes = input)

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> =
        pickerResults(resultCode, intent)
}

class AnsuiOpenDocumentTree : ActivityResultContract<Uri?, Uri?>() {
    override fun createIntent(context: Context, input: Uri?): Intent =
        pickerIntent(context, directory = true, multiple = false).apply {
            input?.let { putExtra(AnsuiEdenActivity.EXTRA_PICKER_INITIAL_URI, it.toString()) }
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        pickerResults(resultCode, intent).firstOrNull()
}

class AnsuiCreateDocument(private val mimeType: String) : ActivityResultContract<String, Uri?>() {
    override fun createIntent(context: Context, input: String): Intent =
        pickerIntent(context, directory = false, multiple = false, mimeTypes = arrayOf(mimeType)).apply {
            val extension = when (mimeType) {
                "text/ini" -> "ini"
                else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
            }
            val filename = if (!extension.isNullOrEmpty() && !input.endsWith(".$extension", true)) {
                "$input.$extension"
            } else input
            putExtra("ansuiPickerCreateName", filename)
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        pickerResults(resultCode, intent).firstOrNull()
}
