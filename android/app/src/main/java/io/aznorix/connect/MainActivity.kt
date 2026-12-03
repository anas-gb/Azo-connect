package io.aznorix.connect

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.*
import android.widget.*

class MainActivity : Activity(), InputManager.InputDeviceListener {
    private lateinit var layout: LinearLayout
    private lateinit var state: TextView
    private lateinit var devices: TextView
    private lateinit var capture: CaptureView
    private lateinit var start: Button
    private lateinit var choose: Button
    private lateinit var pair: Button
    private lateinit var access: Button
    private lateinit var forget: Button
    private val watch = { render() }

    private fun space(dp: Int) = (dp * resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float, bold: Boolean = false) =
        TextView(this).also {
            it.text = value
            it.textSize = size
            it.setTextColor(Color.rgb(22, 48, 48))
            if (bold) it.setTypeface(null, Typeface.BOLD)
            it.setPadding(0, space(8), 0, space(6))
            layout.addView(it)
        }
    private fun button(value: String, action: () -> Unit) = Button(this).also {
        it.text = value
        it.isAllCaps = false
        it.setOnClickListener { action() }
        layout.addView(it)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = space(20)
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.rgb(243,247,245))
        }
        scroll.addView(layout)
        scroll.setOnApplyWindowInsetsListener { v, inset ->
            v.setPadding(0, inset.systemWindowInsetTop, 0, inset.systemWindowInsetBottom)
            inset
        }
        setContentView(scroll)
        label("Azo Connect", 32f, true)
        state = label("", 18f)
        pair = button("Import PC pairing file") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }, 10)
        }
        devices = label("", 16f)
        choose = button("Choose external keyboard") { pickKeyboard() }
        access = button("Enable background keyboard") {
            AlertDialog.Builder(this).setTitle("Forward keys to your PC?")
                .setMessage("During an active session the selected physical keyboard controls your paired PC, including while other apps are open. Touch typing stays on the phone. You can stop from the notification.")
                .setNegativeButton("Cancel", null).setPositiveButton("Open Accessibility") { _, _ ->
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }.show()
        }
        start = button("Start forwarding") {
            if (Link.running) stopService(Intent(this, BridgeService::class.java)) else begin()
        }
        label("Mouse and controller", 21f, true)
        label("Keep this screen open for mouse and controller input. Touch the button below to capture a physical mouse.", 15f)
        capture = CaptureView(this)
        layout.addView(capture)
        button("Release mouse") { capture.releaseInputs() }
        forget = button("Forget this PC") {
            settings.edit().remove("profile").apply()
            render()
        }
    }

    private fun pickKeyboard() {
        val keys = InputDevice.getDeviceIds().mapNotNull { InputDevice.getDevice(it) }.filter { keyboardEligible(it) }
        val labels = listOf("Mouse / controller only") + keys.map { it.name }
        AlertDialog.Builder(this).setTitle("Choose a connected keyboard")
            .setItems(labels.toTypedArray()) { _, index ->
                val d = keys.getOrNull(index - 1)
                settings.edit().putString("keyboard", d?.descriptor ?: "")
                    .putString("keyboardName", d?.name ?: "").apply()
                render()
            }.show()
    }

    private fun begin() {
        if (!settings.getString("keyboard","").isNullOrBlank() && !KeyboardFilter.active) {
            toast("Enable Azo external keyboard in Accessibility, or select mouse / controller only.")
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11)
            return
        }
        if (!requireNotNull(getSystemService(NotificationManager::class.java)).areNotificationsEnabled()) {
            toast("Enable notifications to keep Stop forwarding available.")
            return
        }
        startForegroundService(Intent(this, BridgeService::class.java).setAction("start"))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == 11 && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) begin()
        else if (requestCode == 11) toast("Enable notifications for the forwarding controls.")
    }

    @Deprecated("Platform result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 10 || resultCode != RESULT_OK || Link.running) return
        val uri = data?.data ?: return
        try {
            val raw = contentResolver.openInputStream(uri)!!.bufferedReader().use { reader ->
                val chars = CharArray(16385)
                var n = 0
                while (n < chars.size) {
                    val count = reader.read(chars, n, chars.size - n)
                    if (count < 0) break
                    n += count
                }
                require(n < chars.size)
                String(chars, 0, n)
            }
            val pc = Pairing(raw)
            settings.edit().putString("profile", raw).apply()
            toast("Paired with " + pc.host)
        } catch (e: Exception) { toast("Could not read this pairing file. Select azo-pairing.json from your PC.") }
        render()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    private fun render() {
        if (!::capture.isInitialized) return
        val profile = settings.getString("profile", null)
        val pc = profile?.let { runCatching { org.json.JSONObject(it).getString("host") }.getOrNull() }
        state.text = if (pc == null) "Import a pairing file from your PC to connect." else "PC  " + pc + "\n" + Link.status
        val key = settings.getString("keyboard", "")
        val name = settings.getString("keyboardName", "")
        val attached = InputDevice.getDeviceIds().any { InputDevice.getDevice(it)?.descriptor == key }
        devices.text = if (key.isNullOrEmpty()) "Keyboard forwarding off" else
            "Keyboard  " + name + (if (!attached) " · disconnected" else if (!KeyboardFilter.active) " · enable access"
            else if (Link.online) " · forwarding while unlocked" else " · selected")
        start.text = if (Link.running) "Stop forwarding" else "Start forwarding"
        start.isEnabled = pc != null
        pair.isEnabled = !Link.running
        choose.isEnabled = !Link.running
        forget.isEnabled = !Link.running && pc != null
        access.visibility = if (!key.isNullOrEmpty() && !KeyboardFilter.active) View.VISIBLE else View.GONE
        capture.isEnabled = Link.online
        if (!Link.online) capture.releaseInputs()
    }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean =
        (::capture.isInitialized && capture.padKey(e)) || super.dispatchKeyEvent(e)
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean =
        (::capture.isInitialized && capture.padMotion(e)) || super.dispatchGenericMotionEvent(e)
    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        if (!focus && ::capture.isInitialized) capture.releaseInputs()
    }
    override fun onResume() {
        super.onResume()
        Link.observers.add(watch)
        requireNotNull(getSystemService(InputManager::class.java)).registerInputDeviceListener(this, null)
        render()
    }
    override fun onPause() {
        capture.releaseInputs()
        requireNotNull(getSystemService(InputManager::class.java)).unregisterInputDeviceListener(this)
        Link.observers.remove(watch)
        super.onPause()
    }
    override fun onInputDeviceAdded(deviceId: Int) = render()
    override fun onInputDeviceChanged(deviceId: Int) = render()
    override fun onInputDeviceRemoved(deviceId: Int) { capture.releaseInputs(deviceId); render() }
}
