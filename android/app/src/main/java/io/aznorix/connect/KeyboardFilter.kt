package io.aznorix.connect

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.*
import android.hardware.input.InputManager
import android.os.PowerManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import org.json.JSONObject

internal fun keyboardEligible(d: InputDevice?) = d != null && d.isExternal && !d.isVirtual &&
    d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC && d.supportsSource(InputDevice.SOURCE_KEYBOARD)

private fun virtualKey(code: Int): Int? = when (code) {
    in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 65 + code - KeyEvent.KEYCODE_A
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> 48 + code - KeyEvent.KEYCODE_0
    in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> 112 + code - KeyEvent.KEYCODE_F1
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> 96 + code - KeyEvent.KEYCODE_NUMPAD_0
    else -> specialKeys[code]
}

private val specialKeys = mapOf(
    KeyEvent.KEYCODE_ENTER to 13, KeyEvent.KEYCODE_TAB to 9, KeyEvent.KEYCODE_SPACE to 32,
    KeyEvent.KEYCODE_DEL to 8, KeyEvent.KEYCODE_FORWARD_DEL to 46, KeyEvent.KEYCODE_ESCAPE to 27,
    KeyEvent.KEYCODE_SHIFT_LEFT to 160, KeyEvent.KEYCODE_SHIFT_RIGHT to 161,
    KeyEvent.KEYCODE_CTRL_LEFT to 162, KeyEvent.KEYCODE_CTRL_RIGHT to 163,
    KeyEvent.KEYCODE_ALT_LEFT to 164, KeyEvent.KEYCODE_ALT_RIGHT to 165,
    KeyEvent.KEYCODE_CAPS_LOCK to 20, KeyEvent.KEYCODE_DPAD_LEFT to 37,
    KeyEvent.KEYCODE_DPAD_UP to 38, KeyEvent.KEYCODE_DPAD_RIGHT to 39, KeyEvent.KEYCODE_DPAD_DOWN to 40,
    KeyEvent.KEYCODE_MOVE_HOME to 36, KeyEvent.KEYCODE_MOVE_END to 35,
    KeyEvent.KEYCODE_PAGE_UP to 33, KeyEvent.KEYCODE_PAGE_DOWN to 34, KeyEvent.KEYCODE_INSERT to 45,
    KeyEvent.KEYCODE_COMMA to 188, KeyEvent.KEYCODE_PERIOD to 190, KeyEvent.KEYCODE_SLASH to 191,
    KeyEvent.KEYCODE_MINUS to 189, KeyEvent.KEYCODE_EQUALS to 187, KeyEvent.KEYCODE_GRAVE to 192,
    KeyEvent.KEYCODE_LEFT_BRACKET to 219, KeyEvent.KEYCODE_BACKSLASH to 220,
    KeyEvent.KEYCODE_RIGHT_BRACKET to 221, KeyEvent.KEYCODE_APOSTROPHE to 222, KeyEvent.KEYCODE_SEMICOLON to 186
)

class KeyboardFilter : AccessibilityService(), InputManager.InputDeviceListener {
    companion object {
        var active = false
            private set
    }
    private data class Held(val device: Int, val vk: Int, val epoch: Long)
    private val held = mutableMapOf<Pair<Int,Int>, Held>()
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = release()
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        requireNotNull(getSystemService(InputManager::class.java)).registerInputDeviceListener(this, null)
    }
    override fun onServiceConnected() { active = true }
    override fun onKeyEvent(event: KeyEvent): Boolean {
        val id = event.deviceId to event.keyCode
        if (event.action == KeyEvent.ACTION_UP) {
            val old = held.remove(id) ?: return false
            if (old.epoch == Link.epoch) send(old.vk, false)
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return false
        val old = held[id]
        if (old != null && event.repeatCount > 0) {
            if (old.epoch == Link.epoch) send(old.vk, true)
            return true
        }
        val device = event.device ?: return false
        if (event.repeatCount != 0 || !Link.online || !keyboardEligible(device) ||
            device.descriptor != Link.keyboard || !event.isFromSource(InputDevice.SOURCE_KEYBOARD) ||
            requireNotNull(getSystemService(KeyguardManager::class.java)).isKeyguardLocked ||
            !requireNotNull(getSystemService(PowerManager::class.java)).isInteractive) return false
        val vk = virtualKey(event.keyCode) ?: return false
        if (!send(vk, true)) return false
        held[id] = Held(event.deviceId, vk, Link.epoch)
        return true
    }
    private fun send(vk: Int, down: Boolean) =
        Link.send(JSONObject().put("type", "key").put("vk", vk).put("down", down))

    private fun release(device: Int? = null) {
        val it = held.values.iterator()
        while (it.hasNext()) {
            val key = it.next()
            if (device == null || key.device == device) {
                if (key.epoch == Link.epoch) send(key.vk, false)
                it.remove()
            }
        }
    }

    override fun onInputDeviceRemoved(deviceId: Int) = release(deviceId)
    override fun onInputDeviceAdded(deviceId: Int) {}
    override fun onInputDeviceChanged(deviceId: Int) = release(deviceId)
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() = release()
    override fun onDestroy() {
        active = false
        release()
        unregisterReceiver(screenOff)
        requireNotNull(getSystemService(InputManager::class.java)).unregisterInputDeviceListener(this)
        super.onDestroy()
    }
}
