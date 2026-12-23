package com.linbox.apps.browser

import android.net.Uri
import com.winoid.desktop.DesktopFilePickerBus

/** Browser-local launcher adapters backed by the Ansui Activity-owned SAF chooser. */
internal class DesktopOpenLauncher(private val title:String,private val callback:(Uri?)->Unit){fun launch(types:Array<String>)=DesktopFilePickerBus.open(types,title=title){callback(it?.firstOrNull())}}
internal class DesktopDirectoryLauncher(private val callback:(Uri?)->Unit){fun launch(ignored:Uri?)=DesktopFilePickerBus.tree(result=callback)}
