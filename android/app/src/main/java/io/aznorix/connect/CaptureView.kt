package io.aznorix.connect

import android.content.Context
import android.graphics.Color
import android.view.*
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

class CaptureView(context: Context) : TextView(context) {
    private var mouseButtons = 0
    private val mouseNames = mapOf(1 to "left", 2 to "right", 4 to "middle")
    private var remX = 0f
    private var remY = 0f
    private var scroll = 0f
    private val buttons = mutableSetOf<String>()
    private val hat = mutableSetOf<String>()
    private val axes = FloatArray(6)
    private var deviceId: Int? = null
    private var mouseId: Int? = null
    private var epoch = Link.epoch
    private val names = listOf("lx", "ly", "rx", "ry", "lt", "rt")

    init {
        isFocusableInTouchMode = true
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.rgb(18, 63, 67))
        setPadding(24, 56, 24, 56)
        setOnClickListener {
            if (Link.online) { requestFocus(); requestPointerCapture() }
        }
        label()
    }

    private fun label() {
        text = if (hasPointerCapture()) "Mouse active · tap Release below" else "Capture mouse"
    }
    private fun syncEpoch() {
        if (epoch != Link.epoch) {
            clearMouse()
            clearPad()
            epoch = Link.epoch
        }
    }
    private fun clearMouse() { mouseButtons = 0; remX = 0f; remY = 0f; scroll = 0f; mouseId = null }
    private fun clearPad() { buttons.clear(); hat.clear(); axes.fill(0f); deviceId = null }
    private fun button(name: String, down: Boolean) =
        Link.send(JSONObject().put("type", "mouse_button").put("button", name).put("down", down))

    override fun onPointerCaptureChange(hasCapture: Boolean) {
        super.onPointerCaptureChange(hasCapture)
        if (!hasCapture) releaseMouse()
        label()
    }
    private fun releaseMouse() {
        syncEpoch()
        for ((mask, name) in mouseNames) if (mouseButtons and mask != 0) button(name, false)
        clearMouse()
    }
    override fun onCapturedPointerEvent(e: MotionEvent): Boolean {
        syncEpoch()
        if (!Link.online || e.device?.isExternal != true || !e.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE)) return false
        if (mouseId != null && mouseId != e.deviceId) return true
        mouseId = e.deviceId
        if (e.actionMasked == MotionEvent.ACTION_MOVE) {
            for (i in 0 until e.historySize) { remX += e.getHistoricalX(i); remY += e.getHistoricalY(i) }
            remX += e.x
            remY += e.y
            val dx = remX.toInt()
            val dy = remY.toInt()
            remX -= dx
            remY -= dy
            if (dx != 0 || dy != 0) Link.send(JSONObject().put("type","move")
                .put("dx", dx.coerceIn(-1000,1000)).put("dy", dy.coerceIn(-1000,1000)))
        }
        if (e.actionMasked == MotionEvent.ACTION_SCROLL) {
            scroll += e.getAxisValue(MotionEvent.AXIS_VSCROLL)
            val steps = scroll.toInt()
            scroll -= steps
            if (steps != 0) Link.send(JSONObject().put("type","scroll").put("steps",steps.coerceIn(-10,10)))
        }
        for ((mask, name) in mouseNames) {
            if ((e.buttonState xor mouseButtons) and mask != 0) button(name, e.buttonState and mask != 0)
        }
        mouseButtons = e.buttonState
        return true
    }
    private val padKeys = mapOf(
        KeyEvent.KEYCODE_BUTTON_A to "a", KeyEvent.KEYCODE_BUTTON_B to "b",
        KeyEvent.KEYCODE_BUTTON_X to "x", KeyEvent.KEYCODE_BUTTON_Y to "y",
        KeyEvent.KEYCODE_BUTTON_L1 to "lb", KeyEvent.KEYCODE_BUTTON_R1 to "rb",
        KeyEvent.KEYCODE_BUTTON_THUMBL to "ls", KeyEvent.KEYCODE_BUTTON_THUMBR to "rs",
        KeyEvent.KEYCODE_BUTTON_START to "start", KeyEvent.KEYCODE_BUTTON_SELECT to "back",
        KeyEvent.KEYCODE_DPAD_UP to "up", KeyEvent.KEYCODE_DPAD_DOWN to "down",
        KeyEvent.KEYCODE_DPAD_LEFT to "left", KeyEvent.KEYCODE_DPAD_RIGHT to "right"
    )
    private fun padDevice(d: InputDevice?): Boolean = Link.online && Link.gamepad &&
        d != null && d.isExternal && (d.supportsSource(InputDevice.SOURCE_GAMEPAD) ||
        d.supportsSource(InputDevice.SOURCE_JOYSTICK)) && (deviceId == null || deviceId == d.id)

    fun padKey(e: KeyEvent): Boolean {
        syncEpoch()
        if (!padDevice(e.device) || e.action !in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) return false
        val name = padKeys[e.keyCode] ?: return false
        deviceId = e.deviceId
        if (e.action == KeyEvent.ACTION_DOWN) buttons.add(name) else buttons.remove(name)
        return sendPad()
    }
    fun padMotion(e: MotionEvent): Boolean {
        syncEpoch()
        if (!padDevice(e.device) || !e.isFromSource(InputDevice.SOURCE_JOYSTICK) || e.actionMasked != MotionEvent.ACTION_MOVE) return false
        deviceId = e.deviceId
        fun axis(code: Int): Float {
            val value = e.getAxisValue(code)
            return if (abs(value) <= (e.device?.getMotionRange(code, e.source)?.flat ?: 0f)) 0f else value.coerceIn(-1f,1f)
        }
        axes[0] = axis(MotionEvent.AXIS_X)
        axes[1] = -axis(MotionEvent.AXIS_Y)
        axes[2] = axis(MotionEvent.AXIS_Z)
        axes[3] = -axis(MotionEvent.AXIS_RZ)
        axes[4] = maxOf(0f,axis(MotionEvent.AXIS_LTRIGGER),axis(MotionEvent.AXIS_BRAKE))
        axes[5] = maxOf(0f,axis(MotionEvent.AXIS_RTRIGGER),axis(MotionEvent.AXIS_GAS))
        hat.clear()
        when (axis(MotionEvent.AXIS_HAT_X).roundToInt()) { -1 -> hat.add("left"); 1 -> hat.add("right") }
        when (axis(MotionEvent.AXIS_HAT_Y).roundToInt()) { -1 -> hat.add("up"); 1 -> hat.add("down") }
        return sendPad()
    }
    private fun sendPad(): Boolean {
        val state = JSONObject().put("type","gamepad").put("buttons",JSONArray((buttons + hat).toList()))
        names.forEachIndexed { i, key -> state.put(key, axes[i].toDouble()) }
        return Link.send(state)
    }
    fun releaseInputs(id: Int? = null) {
        syncEpoch()
        if (id == null || id == mouseId) {
            if (hasPointerCapture()) releasePointerCapture()
            releaseMouse()
        }
        if (deviceId != null && (id == null || id == deviceId)) {
            clearPad()
            if (Link.online && Link.gamepad) sendPad()
        }
    }
}
