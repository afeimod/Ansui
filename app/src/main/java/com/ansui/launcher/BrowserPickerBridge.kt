package com.ansui.launcher

import android.net.Uri
import com.winoid.desktop.DesktopFilePickerBus

fun interface UriArrayResult { fun complete(uris: Array<Uri>?) }
fun interface UriResult { fun complete(uri: Uri?) }

/** Java-friendly contract for Activity-owned SAF requests used by Windroid browser features. */
interface BrowserPickerHost {
    fun open(types: Array<String>, multiple: Boolean, title: String, result: UriArrayResult)
    fun tree(title: String, result: UriResult)
    fun save(name: String, mime: String, bytes: ByteArray, result: UriResult)
}

object BrowserPickerBridge {
    @JvmStatic fun install(host: BrowserPickerHost) {
        DesktopFilePickerBus.openHandler = { types, multiple, title, callback ->
            host.open(types, multiple, title, UriArrayResult { callback(it) })
        }
        DesktopFilePickerBus.treeHandler = { title, callback ->
            host.tree(title, UriResult { callback(it) })
        }
        DesktopFilePickerBus.saveHandler = { name, mime, bytes, callback ->
            host.save(name, mime, bytes, UriResult { callback(it) })
        }
    }

    @JvmStatic fun clear() {
        DesktopFilePickerBus.openHandler = null
        DesktopFilePickerBus.directoryHandler = null
        DesktopFilePickerBus.treeHandler = null
        DesktopFilePickerBus.saveHandler = null
    }
}
