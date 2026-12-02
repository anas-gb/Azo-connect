# Azo Connect

**Open-source phone-to-PC input bridge** — designed for Windows PCs without a Bluetooth adapter.

> **Status:** Early development (v0.1 prototype). Android companion app, hardware keyboard/mouse capture, controller forwarding, persistent pairing, and file sharing are **planned, not implemented**.

## Vision
Azo Connect lets an Android phone act as a bridge for a nearby PC over USB tethering or a trusted local network. Future releases will include physical Bluetooth keyboard and mouse capture, virtual gamepads, clipboard, files, reconnect and a polished user interface.

## Current prototype
- Python Windows-side WebSocket server with a token-gated session
- Keyboard and mouse injection through the Windows SendInput API
- Ping/heartbeat and connection state
- JSON protocol with typed events and guardrails
- Local-only defaults and intentional, visible opt-in control

**Security:** Only use on your own devices or ones you have permission to control. The agent currently binds to 127.0.0.1 by default. For USB tethering / LAN, explicitly bind to the relevant interface and use a private trusted network and a unique token. This prototype uses plain WebSockets, not TLS, so avoid untrusted networks. We will add authenticated pairing and end-to-end protection before a public-ready release.

## Getting started (Windows development prototype)
1. Install Python 3.11+.
2. Run `pip install -r desktop/requirements.txt`.
3. Set a strong session token in your environment: `$env:AZO_TOKEN="replace-with-long-random-secret"` in PowerShell.
4. Start: `python desktop/agent.py`.
5. Default server: `ws://127.0.0.1:8765`. Remote access is off until you explicitly set `AZO_HOST` to an interface address.

Example protocol messages are in [docs/protocol.md](docs/protocol.md). No Android APK is available yet.

## Roadmap
- [x] Repository skeleton and Windows input service prototype
- [ ] Native Android Jetpack Compose UI
- [ ] QR pairing and secure identity with device trust/revocation
- [ ] Reconnect and heartbeat on both sides
- [ ] Physical HID input capture on Android (subject to Android device/OS restrictions)
- [ ] Windows tray UI, opt-in startup, visible connection indicators
- [ ] Clipboard, files and media sharing
- [ ] Controller support with an optional, maintained virtual-gamepad driver
- [ ] CI, automated integration tests and release installers

## Architecture
```
Android app (planned)
  -> Authenticated transport / input events
  -> Windows agent (prototype)
  -> Windows SendInput
```

## Contributing
See [CONTRIBUTING.md](CONTRIBUTING.md). Please file issues for bugs, hardware compatibility, and feature proposals.

## License
MIT.
