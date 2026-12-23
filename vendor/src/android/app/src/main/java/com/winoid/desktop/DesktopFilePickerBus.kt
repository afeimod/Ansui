package com.winoid.desktop

import android.net.Uri

/** Activity-owned chooser bridge used by the browser UI. */
object DesktopFilePickerBus {
    var directoryHandler: ((String, (java.io.File?) -> Unit) -> Unit)? = null
    var treeHandler: ((String, (Uri?) -> Unit) -> Unit)? = null
    var openHandler: ((Array<String>, Boolean, String, (Array<Uri>?) -> Unit) -> Unit)? = null
    var saveHandler: ((String, String, ByteArray, (Uri?) -> Unit) -> Unit)? = null
    fun directory(title:String="选择文件夹",result:(java.io.File?)->Unit){val h=directoryHandler;if(h!=null)h(title,result)else result(null)}
    fun tree(title:String="选择文件夹",result:(Uri?)->Unit){val h=treeHandler;if(h!=null)h(title,result)else result(null)}
    fun open(types:Array<String> = arrayOf("*/*"),multiple:Boolean=false,title:String="打开文件",result:(Array<Uri>?)->Unit){val h=openHandler;if(h!=null)h(types,multiple,title,result)else result(null)}
    fun save(name:String,mime:String,bytes:ByteArray,result:(Uri?)->Unit){val h=saveHandler;if(h!=null)h(name,mime,bytes,result)else result(null)}
}
