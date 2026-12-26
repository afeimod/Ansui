// SPDX-License-Identifier: GPL-3.0-or-later
package com.ansui.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import org.yuzu.yuzu_emu.NativeLibrary
import org.yuzu.yuzu_emu.features.input.NativeInput
import org.yuzu.yuzu_emu.features.input.model.NativeAnalog
import org.yuzu.yuzu_emu.features.input.model.NativeButton
import org.yuzu.yuzu_emu.features.input.model.NpadStyleIndex
import org.yuzu.yuzu_emu.features.settings.model.BooleanSetting
import kotlin.math.min
import kotlin.math.sin

/** Shares Ansui geometry, saved layout and paint code with the launcher's controls. */
class EdenControllerView(context: Context, private val surface: View, private val onMenuAction: (String) -> Unit) :
    SwitchView(context, true), SwitchView.PadInputListener {
    private var playerReady = false
    private var menuOpen = false
    private var bootLoading = false
    private var bootPhase = 0f
    private var bootAnimator: ValueAnimator? = null
    private var menuIndex = 0
    private var menuTap = false
    private var menuPage = "menu"
        set(value) {
            navigation.stop()
            menuIndex = if (value in listOf("info", "network", "bluetooth")) 2 else 0
            field = value
        }
    private val menuKeys = mutableSetOf<Int>()
    private var layoutEditAlphaPointer = -1
    private var layoutEditSizePointer = -1
    private var layoutEditAlpha = 1f
    private val menuPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val menuItems = listOf("继续游戏", "暂停 / 继续", "系统信息", "蓝牙状态", "网络状态", "摇杆与按键", "模拟器设置", "退出游戏")
    private var settingsOptions = listOf("系统默认驱动", "安装自定义驱动 ZIP", "使用系统默认驱动", "返回游戏菜单")
    private val pressed = mutableMapOf<Int, Int>()
    private val touches = mutableSetOf<Int>()
    private val axisPorts = mutableMapOf<Int, Int>()
    private var edgePointer = -1
    private var edgeStartX = 0f
    private var edgeStartY = 0f
    private var edgeSide = 0
    private var edgeTriggered = false
    // Order is PadGeometry's 18 controls; use enum values to avoid silent fallback to A.
    private val controls = arrayOf(
        NativeButton.LStick, NativeButton.RStick,
        NativeButton.DLeft, NativeButton.DUp, NativeButton.DRight, NativeButton.DDown,
        NativeButton.A, NativeButton.B, NativeButton.X, NativeButton.Y,
        NativeButton.L, NativeButton.Capture, NativeButton.Minus, NativeButton.Plus,
        NativeButton.R, NativeButton.Home, NativeButton.ZL, NativeButton.ZR
    )

    init {
        configureGameOverlay(this)
        isFocusable = false
        pad.editMode = false
    }

    private fun port() = if (NativeInput.getStyleIndex(0) == NpadStyleIndex.Handheld) 8 else 0

    private fun ensurePlayerReady() {
        if (!playerReady) {
            NativeInput.ensurePlayerOneConnected()
            playerReady = true
        }
    }

    private fun closeMenu() {
        navigation.stop()
        menuOpen = false
        invalidate()
    }

    override fun navigateDirection(code: Int) {
        if (!menuOpen || menuPage in listOf("info", "bluetooth", "network")) return
        val step = if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
        if (menuPage == "opacity" && menuIndex == 0 &&
            (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            val selected = pad.selected
            if (selected < 0) return
            val value = if (pad.noBody()) pad.controlOpacity(selected) else pad.bodyOpacity(selected)
            setOpacity(value + step * .05f)
        } else {
            menuIndex = (menuIndex + step).coerceIn(0, menuRows().lastIndex)
        }
        invalidate()
    }

    private fun menuButton(code: Int, down: Boolean) {
        when (code) {
            in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT -> navigation.key(code, down)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_A -> if (down) activateMenuRow(menuIndex)
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_B -> if (down) handleBack()
        }
    }

    fun handleMenuKey(event: KeyEvent): Boolean {
        val code = event.keyCode
        val home = code == KeyEvent.KEYCODE_BUTTON_MODE || code == KeyEvent.KEYCODE_HOME
        val capture = code == KeyEvent.KEYCODE_SYSRQ
        if (event.action == KeyEvent.ACTION_UP) {
            if (!menuKeys.remove(code)) return false
            if (menuOpen) menuButton(code, false)
            return true
        }
        if (event.repeatCount > 0) return code in menuKeys
        if (!home && !capture && (!menuOpen || !(KeyEvent.isGamepadButton(code) ||
                code in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER ||
                code in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_B)))) return false
        when {
            capture -> onMenuAction("capture")
            home -> if (menuOpen) closeMenu() else { releaseAll(); showMenu("menu") }
            else -> menuButton(code, true)
        }
        menuKeys.add(code)
        return true
    }

    fun handleMenuMotion(event: MotionEvent): Boolean {
        if (!menuOpen || !event.isFromSource(InputDevice.SOURCE_JOYSTICK)) return false
        navigation.motion(event)
        return true
    }

    override fun button(control: Int, down: Boolean) {
        if (control !in controls.indices) return
        if (control == 11) {
            if (down) onMenuAction("capture")
            return
        }
        if (control == 15) {
            if (!down) post {
                if (menuOpen) closeMenu() else { releaseAll(); showMenu("menu") }
            }
            return
        }
        if (menuOpen) {
            menuButton(PadGeometry.CODES[control], down)
            return
        }
        if (!NativeLibrary.isRunning()) return
        val button = controls[control]
        if (down) {
            ensurePlayerReady()
            if (pressed.containsKey(control)) return
            val player = port()
            pressed[control] = player
            NativeInput.onOverlayButtonEvent(player, button, NativeInput.ButtonState.PRESSED)
        } else {
            val player = pressed.remove(control) ?: return
            NativeInput.onOverlayButtonEvent(player, button, NativeInput.ButtonState.RELEASED)
        }
    }

    override fun axis(stick: Int, x: Float, y: Float) {
        if (menuOpen) {
            if (stick == 0) navigation.axis(x, y)
            return
        }
        if (!NativeLibrary.isRunning() || stick !in 0..1) return
        if (x != 0f || y != 0f) ensurePlayerReady()
        val player = port()
        val previous = axisPorts.put(stick, player)
        if (previous != null && previous != player)
            NativeInput.onOverlayJoystickEvent(previous, NativeAnalog.from(stick), 0f, 0f)
        val length = kotlin.math.sqrt(x * x + y * y).coerceAtLeast(1f)
        NativeInput.onOverlayJoystickEvent(player, NativeAnalog.from(stick), x / length, -y / length)
    }

    fun handleBack(): Boolean {
        if (pad.editMode || pad.bodyEditMode) {
            pad.editMode = false
            pad.bodyEditMode = false
            context.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().putBoolean("layoutEdit", false).apply()
            invalidate()
            return true
        }
        if (!menuOpen) return false
        when (menuPage) {
            "menu" -> closeMenu()
            "opacity" -> menuPage = "overlay"
            else -> menuPage = "menu"
        }
        invalidate()
        return true
    }

    fun setBootLoading(loading: Boolean) {
        bootLoading = loading
        updateBootAnimator()
        invalidate()
    }

    fun openOverlayEditor(controllerless: Boolean) {
        val prefs = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("controllerless", controllerless).putBoolean("layoutEdit", true).apply()
        pad.editMode = controllerless
        pad.bodyEditMode = !controllerless
        closeMenu()
    }

    fun showSettingsPageForUser() {
        showMenu("settings")
    }

    fun setDriverOptions(options: List<String>) {
        settingsOptions = options.take(6) + listOf("安装自定义驱动 ZIP", "使用系统默认驱动", "返回游戏菜单")
        if (menuPage == "settings") menuIndex = menuIndex.coerceAtMost(settingsOptions.lastIndex)
        invalidate()
    }

    private fun updateBootAnimator() {
        if (bootLoading && isAttachedToWindow && windowVisibility == View.VISIBLE && isShown) {
            if (bootAnimator != null) return
            bootAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1800L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { bootPhase = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            bootAnimator?.cancel()
            bootAnimator?.removeAllUpdateListeners()
            bootAnimator = null
        }
    }

    private fun drawBootLoading(canvas: Canvas) {
        val screen = gameScreenBounds()
        val scale = min(screen.width() / 1280f, screen.height() / 720f)
        if (scale <= 0f) return
        canvas.save()
        canvas.clipRect(screen)
        canvas.drawColor(Color.BLACK)
        canvas.translate(screen.centerX(), screen.centerY())
        canvas.scale(scale, scale)
        val slide = (1f - (bootPhase / .23f).coerceIn(0f, 1f)).let { it * it * 52f }
        menuPaint.color = Color.WHITE
        menuPaint.style = Paint.Style.STROKE
        menuPaint.strokeWidth = 7f
        menuPaint.alpha = 255
        val joycon = RectF(-69f, -91f, -8f, 55f)
        canvas.drawRoundRect(joycon, 23f, 23f, menuPaint)
        menuPaint.style = Paint.Style.FILL
        canvas.drawCircle(-38f, -47f, 12f, menuPaint)
        joycon.set(8f, -91f - slide, 69f, 55f - slide)
        canvas.drawRoundRect(joycon, 23f, 23f, menuPaint)
        menuPaint.color = Color.BLACK
        canvas.drawCircle(38f, 10f - slide, 12f, menuPaint)
        menuPaint.color = Color.WHITE
        menuPaint.textAlign = Paint.Align.CENTER
        menuPaint.textSize = 22f
        canvas.drawText("加载中…", 0f, 126f, menuPaint)
        for (i in 0..2) {
            menuPaint.alpha = (90 + 165 * ((sin((bootPhase * 2f - i * .3f) * Math.PI) + 1f) / 2f)).toInt()
            canvas.drawCircle(498f + i * 16f, 286f, 4f, menuPaint)
        }
        menuPaint.alpha = 255
        canvas.restore()
    }

    private fun menuRows() = when (menuPage) {
        "info" -> listOf("游戏运行中", "操作与状态显示在机身屏幕内", "返回菜单")
        "bluetooth" -> listOf("蓝牙状态由设备提供", "此页面仅在机身屏幕显示", "返回菜单")
        "network" -> listOf("网络连接状态由设备提供", "此页面仅在机身屏幕显示", "返回菜单")
        "overlay" -> listOf("编辑机身按键布局", "编辑无机身按键布局", "调整选中按键透明度", "返回游戏菜单")
        "opacity" -> listOf("拖动/点按此条设置选中按键透明度", "返回按键菜单")
        "settings" -> settingsOptions
        else -> menuItems
    }

    private fun showMenu(page: String) {
        menuOpen = true
        menuPage = page
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bootLoading) drawBootLoading(canvas)
        if (pad.editMode || pad.bodyEditMode) drawLayoutEditorHud(canvas)
        if (!menuOpen) return
        val target = screenRectInOverlay()
        if (target.width() <= 0f || target.height() <= 0f) return
        val save = canvas.save()
        canvas.translate(target.left, target.top)
        val bounds = RectF(0f, 0f, target.width(), target.height())
        canvas.clipRect(bounds)
        canvas.drawRect(bounds, menuPaint.apply { color = 0x99000000.toInt(); style = Paint.Style.FILL })
        val panel = RectF(bounds.width() * .025f, bounds.height() * .025f,
            bounds.width() * .975f, bounds.height() * .975f)
        menuPaint.color = 0xff111820.toInt(); menuPaint.style = Paint.Style.FILL
        canvas.drawRoundRect(panel, 18f, 18f, menuPaint)
        menuPaint.color = 0xff8fd12f.toInt(); menuPaint.style = Paint.Style.STROKE; menuPaint.strokeWidth = 3f
        canvas.drawRoundRect(panel, 18f, 18f, menuPaint)
        menuPaint.style = Paint.Style.FILL; menuPaint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        menuPaint.textAlign = Paint.Align.LEFT
        menuPaint.textSize = (bounds.height() * .038f).coerceIn(16f, 30f); menuPaint.color = Color.WHITE
        val title = when (menuPage) { "info" -> "系统信息"; "bluetooth" -> "蓝牙状态"; "network" -> "网络状态"; "overlay" -> "摇杆与按键"; "opacity" -> "按键透明度"; "settings" -> "模拟器设置"; else -> "游戏菜单" }
        canvas.drawText(title, panel.left + 22f, panel.top + 42f, menuPaint)
        menuPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        menuPaint.textAlign = Paint.Align.LEFT
        menuPaint.textSize = (bounds.height() * .029f).coerceIn(13f, 22f)
        val rows = menuRows()
        val rowAreaTop = panel.top + 58f
        val rowAreaBottom = panel.bottom - 55f
        val rowH = (rowAreaBottom - rowAreaTop) / rows.size
        rows.forEachIndexed { index, label ->
            val top = rowAreaTop + index * rowH
            if (index == menuIndex) {
                menuPaint.color = 0xff273644.toInt()
                canvas.drawRoundRect(RectF(panel.left + 12f, top, panel.right - 12f, top + rowH - 4f), 8f, 8f, menuPaint)
            }
            menuPaint.color = if (index == menuIndex) 0xffa8ed52.toInt() else Color.WHITE
            canvas.drawText(label, panel.left + 24f, top + rowH * .62f, menuPaint)
            if (menuPage == "opacity" && index == 0) {
                val selected = pad.selected
                val value = if (selected < 0) .5f else if (pad.noBody()) pad.controlOpacity(selected) else pad.bodyOpacity(selected)
                val left = panel.left + panel.width() * .25f
                val right = panel.right - panel.width() * .12f
                val railY = top + rowH * .82f
                menuPaint.color = 0xff66717c.toInt(); menuPaint.strokeWidth = 8f
                canvas.drawLine(left, railY, right, railY, menuPaint)
                menuPaint.color = 0xff8fd12f.toInt(); canvas.drawLine(left, railY, left + (right-left)*value, railY, menuPaint)
                menuPaint.style = Paint.Style.FILL; canvas.drawCircle(left + (right-left)*value, railY, 12f, menuPaint)
                menuPaint.color = 0xffc4cbd1.toInt(); menuPaint.textSize = (bounds.height()*.018f).coerceIn(10f,15f)
                canvas.drawText(if(selected<0) "先选中一个按键" else "${(value*100).toInt()}%", panel.left+24f, railY+6f, menuPaint)
            }
        }
        menuPaint.color = 0xffc4cbd1.toInt(); menuPaint.textSize = (bounds.height() * .018f).coerceIn(10f, 15f)
        canvas.drawText("方向键选择 · A 确定 · B 返回", panel.left + 20f, panel.bottom - 16f, menuPaint)
        canvas.restoreToCount(save)
    }

    private fun handleMenuTouch(x: Float, y: Float): Boolean {
        val target = screenRectInOverlay()
        val bounds = RectF(0f, 0f, target.width(), target.height())
        val localX = x - target.left
        val localY = y - target.top
        val panel = RectF(bounds.width() * .025f, bounds.height() * .025f,
            bounds.width() * .975f, bounds.height() * .975f)
        if (localX < panel.left || localX > panel.right || localY < panel.top || localY > panel.bottom) { handleBack(); return true }
        val rows = menuRows().size
        val rowAreaTop = panel.top + 58f
        val rowAreaBottom = panel.bottom - 55f
        val rowH = (rowAreaBottom - rowAreaTop) / rows
        if (localY < rowAreaTop || localY >= rowAreaBottom) return true
        menuIndex = ((localY - rowAreaTop) / rowH).toInt().coerceIn(0, rows - 1)
        val fraction = (localX - panel.left - panel.width() * .25f) / (panel.width() * .63f)
        activateMenuRow(menuIndex, fraction)
        return true
    }

    private fun setOpacity(value: Float) {
        if (pad.noBody()) pad.setControlOpacity(pad.selected, value)
        else pad.setBodyOpacity(pad.selected, value)
    }

    private fun activateMenuRow(index: Int, fraction: Float? = null) {
        when (menuPage) {
            "info", "bluetooth", "network" -> menuPage = "menu"
            "overlay" -> {
                when(index) {
                    0 -> openOverlayEditor(controllerless = false)
                    1 -> openOverlayEditor(controllerless = true)
                    2 -> menuPage = "opacity"
                    else -> menuPage = "menu"
                }
            }
            "opacity" -> {
                if (index == 1) menuPage = "overlay" else {
                    val selected = pad.selected
                    if (selected >= 0) {
                        if (fraction != null) setOpacity(fraction)
                    } else android.widget.Toast.makeText(context, "请先选中要调整的按键", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            "settings" -> {
                val driverCount = (settingsOptions.size - 3).coerceAtLeast(0)
                when {
                    index < driverCount -> onMenuAction("selectDriver:$index")
                    index == driverCount -> onMenuAction("driverInstall")
                    index == driverCount + 1 -> onMenuAction("driverSystem")
                    else -> menuPage = "menu"
                }
            }
            else -> when(index) {
                0 -> { closeMenu(); onMenuAction("continue") }
                1 -> onMenuAction("pause")
                2 -> menuPage = "info"
                3 -> menuPage = "bluetooth"
                4 -> menuPage = "network"
                5 -> menuPage = "overlay"
                6 -> onMenuAction("settings")
                7 -> { closeMenu(); onMenuAction("exit") }
            }
        }
        invalidate()
    }

    private fun screenRectInOverlay(): RectF {
        val origin = IntArray(2)
        val target = IntArray(2)
        getLocationOnScreen(origin)
        surface.getLocationOnScreen(target)
        return RectF((target[0] - origin[0]).toFloat(), (target[1] - origin[1]).toFloat(),
            (target[0] - origin[0] + surface.width).toFloat(), (target[1] - origin[1] + surface.height).toFloat())
    }

    private fun drawLayoutEditorHud(canvas: Canvas) {
        val target = screenRectInOverlay()
        val save = canvas.save()
        canvas.translate(target.left, target.top)
        val w = target.width(); val h = target.height()
        val panel = RectF(w*.12f, h*.82f, w*.88f, h*.98f)
        menuPaint.color = 0xdd111820.toInt(); menuPaint.style = Paint.Style.FILL
        canvas.drawRoundRect(panel, 12f, 12f, menuPaint)
        val title = if (pad.noBody()) "无机身按键布局：拖动按键独立调整位置 / 大小" else "机身按键布局：拖动按键移动，拖外圈调整大小"
        menuPaint.color = Color.WHITE; menuPaint.textSize = (h*.022f).coerceIn(11f,17f); menuPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(title, panel.left+12f, panel.top+22f, menuPaint)
        menuPaint.color = 0xff65717d.toInt(); menuPaint.strokeWidth = 6f
        canvas.drawLine(panel.left+22f,panel.top+42f,panel.right-22f,panel.top+42f,menuPaint)
        menuPaint.color = 0xff8fd12f.toInt(); val ratio=layoutEditAlpha
        canvas.drawLine(panel.left+22f,panel.top+42f,panel.left+22f+(panel.width()-44f)*ratio,panel.top+42f,menuPaint)
        menuPaint.style = Paint.Style.FILL; canvas.drawCircle(panel.left+22f+(panel.width()-44f)*ratio,panel.top+42f,9f,menuPaint)
        menuPaint.textAlign=Paint.Align.RIGHT; menuPaint.textSize=(h*.019f).coerceIn(10f,15f)
        canvas.drawText("透明度 ${(ratio*100).toInt()}%",panel.right-12f,panel.top+22f,menuPaint)
        if (pad.selected >= 0) {
            val size = if (pad.noBody()) pad.keySize(pad.selected) else pad.bodySizeValue(pad.selected)
            menuPaint.textAlign = Paint.Align.LEFT
            canvas.drawText("按键大小 ${(size*100).toInt()}% · 在图示上拖动尺寸滑块", panel.left+12f, panel.top+63f, menuPaint)
        }
        canvas.restoreToCount(save)
    }

    private fun updateLayoutOpacity(x: Float) {
        val target=screenRectInOverlay()
        val panelLeft=target.left+target.width()*.12f+22f
        val panelWidth=target.width()*.76f-44f
        layoutEditAlpha=((x-panelLeft)/panelWidth).coerceIn(.1f,1f)
        val selected=pad.selected
        if(selected>=0){ if(pad.noBody()) pad.setControlOpacity(selected,layoutEditAlpha) else pad.setBodyOpacity(selected,layoutEditAlpha) }
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (pad.editMode || pad.bodyEditMode) {
            val target=screenRectInOverlay()
            val sliderTop=target.top+target.height()*.82f
            if (layoutEditAlphaPointer>=0) {
                val idx=event.findPointerIndex(layoutEditAlphaPointer)
                if (idx>=0 && event.actionMasked==MotionEvent.ACTION_MOVE) updateLayoutOpacity(event.getX(idx))
                if (event.actionMasked==MotionEvent.ACTION_UP || event.actionMasked==MotionEvent.ACTION_CANCEL) layoutEditAlphaPointer=-1
                return true
            }
            if (event.actionMasked==MotionEvent.ACTION_DOWN && event.y>=sliderTop) {
                layoutEditAlphaPointer=event.getPointerId(event.actionIndex)
                updateLayoutOpacity(event.x)
                return true
            }
        }
        val bounds = screenRectInOverlay()
        if (menuOpen) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                menuTap = bounds.contains(event.x, event.y) && !(pad.noBody() && pad.event(event))
                if (!menuTap && !pad.noBody()) pad.event(event)
            } else if (!menuTap) {
                pad.event(event)
            } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                handleMenuTouch(event.x, event.y)
            }
            return true
        }
        // DrawerLayout's handset edge is ignored; detect gestures on the inner screen only.
        val actionIndex = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val id = event.getPointerId(actionIndex)
                val x = event.getX(actionIndex)
                val y = event.getY(actionIndex)
                val edgeBand = 30f * resources.displayMetrics.density
                if (edgePointer < 0 && bounds.contains(x, y)) {
                    val fromLeft = x <= bounds.left + edgeBand
                    val fromRight = x >= bounds.right - edgeBand
                    if (fromLeft || fromRight) {
                        edgePointer = id
                        edgeSide = if (fromRight) 1 else -1
                        edgeStartX = x
                        edgeStartY = y
                        edgeTriggered = false
                    }
                }
            }
        }
        val edgeGestureOwnsEvent = edgePointer >= 0 && event.findPointerIndex(edgePointer) >= 0
        if (!edgeGestureOwnsEvent) super.onTouchEvent(event)
        val index = event.actionIndex
        val id = event.getPointerId(index)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (id == edgePointer) return true
                if (!gameOwnsPointer(id) && BooleanSetting.TOUCHSCREEN.getBoolean() && bounds.contains(event.getX(index), event.getY(index)) && NativeLibrary.isRunning()) {
                    touches.add(id)
                    NativeInput.onTouchPressed(id, event.getX(index) - bounds.left, event.getY(index) - bounds.top)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (edgePointer >= 0 && !edgeTriggered) {
                    val pointerIndex = event.findPointerIndex(edgePointer)
                    if (pointerIndex >= 0) {
                        val dx = event.getX(pointerIndex) - edgeStartX
                        val dy = event.getY(pointerIndex) - edgeStartY
                        val threshold = (bounds.width() * .13f).coerceIn(54f, 120f)
                        if (kotlin.math.abs(dx) > threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.3f &&
                            (edgeSide < 0 && dx > 0 || edgeSide > 0 && dx < 0)) {
                            edgeTriggered = true
                        }
                    }
                }
                if (NativeLibrary.isRunning()) {
                    for (i in 0 until event.pointerCount) if (event.getPointerId(i) in touches) {
                        NativeInput.onTouchMoved(event.getPointerId(i),
                            (event.getX(i) - bounds.left).coerceIn(0f, bounds.width()),
                            (event.getY(i) - bounds.top).coerceIn(0f, bounds.height()))
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (id == edgePointer) {
                    val openMenuAfterSwipe = edgeTriggered
                    edgePointer = -1; edgeSide = 0; edgeTriggered = false
                    if (openMenuAfterSwipe) post { releaseAll(); showMenu("menu") }
                }
                if (touches.remove(id) && NativeLibrary.isRunning()) NativeInput.onTouchReleased(id)
            }
            MotionEvent.ACTION_CANCEL -> { edgePointer = -1; edgeSide = 0; edgeTriggered = false; releaseAll() }
        }
        return true
    }

    fun releaseAll() {
        menuKeys.clear()
        menuTap = false
        resetGameInput()
        if (NativeLibrary.isRunning()) {
            pressed.toMap().forEach { (control, player) ->
                NativeInput.onOverlayButtonEvent(player, controls[control], NativeInput.ButtonState.RELEASED)
            }
            touches.forEach { NativeInput.onTouchReleased(it) }
            for (player in intArrayOf(0, 8)) for (stick in NativeAnalog.entries)
                NativeInput.onOverlayJoystickEvent(player, stick, 0f, 0f)
        }
        pressed.clear()
        touches.clear()
        axisPorts.clear()
        playerReady = false
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); updateBootAnimator() }
    override fun onDetachedFromWindow() { bootAnimator?.cancel(); bootAnimator = null; releaseAll(); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(changedView: View, visibility: Int) { super.onVisibilityChanged(changedView, visibility); updateBootAnimator() }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); updateBootAnimator() }
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (!hasWindowFocus) releaseAll()
        super.onWindowFocusChanged(hasWindowFocus)
    }
}
