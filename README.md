# Azo Connect

Use a keyboard, mouse or standard controller paired to an Android phone on a Windows PC over Wi-Fi, Ethernet LAN or USB tethering. The PC can use its existing network connection without a Bluetooth adapter.

**Development build.** Open [the Android Studio setup guide](android/README.md) for installation, pairing and a hardware test. The Android app supports Android 10 and later. The Windows receiver requires Python 3.11 or later.

| Input | Phone behavior |
| --- | --- |
| Selected external keyboard | A user-enabled key filter forwards mapped keys to the PC while the phone is unlocked, including when another app is open. The session has a Stop control in the notification. |
| External mouse | Use relative pointer capture in the focused Azo Connect screen. |
| Controller | Use the focused app with the optional Windows virtual Xbox backend. |

Start the receiver with `py desktop/start_bridge.py`. Import its private pairing file on Android. Sessions use TLS, verify the paired PC, and reconnect after network loss. Windows accepts a single authenticated input session. The earlier loopback development entry point `desktop/agent.py` still supports the original token-based protocol.

Headset audio, BLE/serial services, file sharing and PC tray controls are future work. See the [wire protocol](docs/protocol.md) and [contributing guide](CONTRIBUTING.md).

MIT.
