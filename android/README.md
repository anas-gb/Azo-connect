# Android Studio setup

1. Open the repository's **android** folder as a project in Android Studio. Sync Gradle with JDK 17 and install Android SDK Platform 35 when prompted. Connect an Android 10+ phone with USB debugging enabled, accept its debugging prompt, choose the phone and click **Run**.
2. On Windows install Python 3.11+ and run the commands below from the repository root. Keep the console open. Choose the Windows IPv4 address on the same network as your phone. With USB tethering use the tether adapter's IPv4 address from `ipconfig`. Allow the receiver through Windows Firewall for that trusted interface if prompted.
   ```powershell
   py -m pip install -r desktop/requirements.txt
   py desktop/start_bridge.py
   ```
3. Copy the **azo-pairing.json** file printed by the receiver to your phone over USB. If USB file transfer temporarily interrupts tethering, enable tethering again before starting the session. Tap **Import PC pairing file** and select the file. The file contains a bearer credential. Keep it private and delete transfer copies after import. The app remembers the paired PC.
4. Pair your keyboard in Android's Bluetooth settings. Tap **Choose external keyboard**, select its name, then **Enable background keyboard** and enable **Azo external keyboard** in Android Accessibility. Enable notifications when prompted. Tap **Start forwarding**. You can use mouse/controller mode without enabling accessibility.
5. Open Notepad on the PC. On the phone press Home and open a text field. Type with the chosen keyboard, check that text goes to Notepad, hold and release an arrow, then type using the phone's touchscreen. Stop from the notification and confirm the physical keyboard types locally again.

## Device behavior

| Device or state | Behavior |
| --- | --- |
| Selected physical keyboard | Mapped keys go to Windows while the phone is awake, unlocked, and the TLS session is ready. Includes key-down/up, repeat, common US punctuation and modifiers. Android may reserve system shortcuts. The external keyboard fallback is local if the session is offline or stopped. |
| External mouse | Open Azo Connect, tap **Capture mouse**, then use relative movement, left/right/middle buttons and the vertical wheel. Touch **Release mouse** on the phone to return it. Android releases pointer capture on focus loss. |
| Standard gamepad | Keep Azo Connect focused. Standard gamepad button, D-pad, stick and analog trigger events go to an optional virtual Xbox 360 controller. Hardware layouts vary. |
| Lost connection | During an active session the phone retries the saved PC. The receiver releases held inputs on disconnect. Release and press a key/button again after reconnect. Restart a session manually after Stop, reboot or process death. |
| Other Bluetooth services | Android owns the Bluetooth connection. Windows sees forwarded input. Headset audio, calls, BLE GATT and serial devices require separate implementations. |

### Optional gamepad output

On Windows, the Python `vgamepad` Xbox backend requires the ViGEmBus driver, which is retired. Use this experimental mode only on a setup where you have already chosen to use that driver. Some versions of the package launch a driver installer. The default keyboard/mouse setup has no gamepad dependency. With the backend installed, launch `py desktop/start_bridge.py --gamepad`, open `joy.cpl` on the PC and move a stick while Azo Connect is open on the phone.

### Pairing and troubleshooting

- **PC offline** usually means the PC IPv4 address, firewall rule, network isolation or receiver is preventing a connection. Only one authenticated client can control the PC at a time.
- **Pairing failed** means the certificate or token didn't match, or certificate validation failed. Check the clock and import the file created by the current receiver. If the PC changes IP address, start the receiver at the new address and reimport its file.
- To revoke a copied credential, stop the receiver, remove `token.txt` from the current user's `%LOCALAPPDATA%\Azo Connect` folder, restart and reimport the new profile. Keep the identity PEM on the PC.
- If Android does not deliver keys, verify that the keyboard appears in **Choose external keyboard** and that Azo's key-filter service is enabled. Only one Android accessibility service can filter key events at a time. A disconnected or unsupported keyboard can still control the phone.
- Windows input uses SendInput in the current user's desktop session. Elevated programs and some games may ignore synthetic input. Test in Notepad first.
- Build from a Windows terminal with `android\gradlew.bat -p android :app:assembleDebug`. The APK is under `android/app/build/outputs/apk/debug/`.
