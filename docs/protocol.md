# Wire protocol v0.1 (experimental)

JSON objects sent over WebSocket. Max accepted message size: 4096 bytes.

First message **must** be:
```json
{"type":"hello","token":"YOUR_SECRET"}
```
Server replies `{"type":"ready","protocol":1}` or closes the connection.

Once authenticated, client can send:
```json
{"type":"move","dx":12,"dy":-8}
{"type":"mouse_button","button":"left","down":true}
{"type":"mouse_button","button":"left","down":false}
{"type":"scroll","steps":-1}
{"type":"key","vk":65,"down":true}
{"type":"key","vk":65,"down":false}
{"type":"ping"}
```

The server replies to ping with `{"type":"pong"}`.

Values are validated and clamped where applicable. Key input uses Windows virtual key codes. Clients must send key and mouse-button release events. An abrupt disconnect releases any keys/buttons tracked for that client. Input is allowed only while the Windows agent is visibly running, with an explicit host and token.

The Android client connects using WSS with the receiver certificate from the imported profile as its trust anchor. The legacy desktop development entry point uses plain WebSockets. The receiver admits one authenticated client at a time (close 1013 when busy, 1008 for bad credentials). Transport-level WebSocket pings detect lost connections.

The ready reply includes a boolean `gamepad` capability. If true, the client may send complete controller snapshots:
```json
{"type":"gamepad","buttons":["a","lb"],"lx":0.1,"ly":0,"rx":0,"ry":0,"lt":0,"rt":0.8}
```
Stick axes range from -1 to 1 with positive Y up. Triggers range from 0 to 1. Buttons are a subset of a, b, x, y, lb, rb, start, back, ls, rs, up, down, left, right. Focus loss and device removal send neutral state. Disconnect also resets the virtual pad.
