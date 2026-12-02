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

This version does not include transport encryption, reconnect, trusted device storage or controller / file transfer. Do **not** treat the hello token as secure over an untrusted network; TLS, authenticated pairing and scoped authorization are required for production.
