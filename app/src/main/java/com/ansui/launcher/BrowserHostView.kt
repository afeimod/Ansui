package com.ansui.launcher

import android.content.Context
import android.view.KeyEvent
import android.widget.FrameLayout
import com.linbox.apps.browser.BrowserQuickBus
import com.nokia.ultra.BrowserPanel

/** Nokia-reference native browser host: toolbar, zoom, menus and handset mapping live in BrowserPanel. */
class BrowserHostView(
    context: Context,
    private val onExit: () -> Unit,
    private val openInternalFolderPicker: () -> Unit,
    displayDensity: Float
) : FrameLayout(context) {
    private lateinit var panel: BrowserPanel

    init {
        val activity = context as? android.app.Activity
            ?: throw IllegalArgumentException("BrowserHostView requires Activity context")
        panel = BrowserPanel(activity, object : BrowserPanel.Host {
            override fun onUserOperation() { (activity as? MainActivity)?.console?.keyPulse() }
            override fun showMessage(title: String, message: String) {
                android.widget.Toast.makeText(activity, "$title：$message", android.widget.Toast.LENGTH_SHORT).show()
            }

            override fun onFullscreenChanged(fullscreen: Boolean) {
                activity.window.decorView.systemUiVisibility = if (fullscreen) 5894 else 0
            }
            override fun onExitRequested() { onExit() }
            override fun onRequestLocalTree() {
                openInternalFolderPicker.invoke()
            }
            override fun onManualImeChanged(open: Boolean) {
                (context as? MainActivity)?.setBrowserImeEnabled(open)
                if (!open) {
                    val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    val decor = activity.window.decorView
                    imm.hideSoftInputFromWindow(decor.windowToken, 0)
                }
            }
        })
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun showBrowserMenu() { panel.showMenu() }
    fun dispatchKey(event: KeyEvent): Boolean = panel.dispatchGameKey(event)
    fun dispatchControl(control: String, down: Boolean): Boolean = panel.dispatchHandsetKey(control, down)
    fun onBackPressed(): Boolean = panel.onBackPressed()
    fun releaseInputForOverlay() { panel.releaseInputForOverlay() }
    fun releaseInputForWindowFocusLoss() { panel.releaseInputForWindowFocusLoss() }
    fun onPause() { panel.onPause() }
    fun onResume() { panel.onResume() }
    fun closeManualIme() { panel.closeManualIme() }
    fun acceptLocalFolder(folder: java.io.File): Boolean = panel.acceptLocalFolder(folder)
}
