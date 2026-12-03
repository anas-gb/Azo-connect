"""Azo Connect experimental Windows input bridge.

This is a developer prototype: only run with user consent on trusted networks.
"""
import asyncio
import ctypes
import json
import logging
import os
import sys

from websockets.asyncio.server import serve
from websockets.exceptions import ConnectionClosed

ULONG_PTR = ctypes.c_size_t

class MOUSEINPUT(ctypes.Structure):
    _fields_ = [("dx", ctypes.c_long), ("dy", ctypes.c_long),
                ("mouseData", ctypes.c_ulong), ("dwFlags", ctypes.c_ulong),
                ("time", ctypes.c_ulong), ("dwExtraInfo", ULONG_PTR)]

class KEYBDINPUT(ctypes.Structure):
    _fields_ = [("wVk", ctypes.c_ushort), ("wScan", ctypes.c_ushort),
                ("dwFlags", ctypes.c_ulong), ("time", ctypes.c_ulong),
                ("dwExtraInfo", ULONG_PTR)]

class INPUTUNION(ctypes.Union):
    _fields_ = [("mi", MOUSEINPUT), ("ki", KEYBDINPUT)]

class INPUT(ctypes.Structure):
    _fields_ = [("type", ctypes.c_ulong), ("data", INPUTUNION)]

USER32 = None
if sys.platform == "win32":
    USER32 = ctypes.WinDLL("user32", use_last_error=True)
    USER32.SendInput.argtypes = [ctypes.c_uint, ctypes.POINTER(INPUT), ctypes.c_int]
    USER32.SendInput.restype = ctypes.c_uint
INPUT_MOUSE, INPUT_KEYBOARD = 0, 1
MOVE, WHEEL = 0x0001, 0x0800
BUTTONS = {"left": (0x0002, 0x0004), "right": (0x0008, 0x0010),
           "middle": (0x0020, 0x0040)}

def inject(*, mouse=None, key=None):
    if mouse is not None:
        event = INPUT(type=INPUT_MOUSE, data=INPUTUNION(mi=mouse))
    else:
        event = INPUT(type=INPUT_KEYBOARD, data=INPUTUNION(ki=key))
    if USER32.SendInput(1, ctypes.byref(event), ctypes.sizeof(INPUT)) != 1:
        raise OSError("Windows SendInput failed")

def integer(value, lo, hi):
    if type(value) is not int or not lo <= value <= hi:
        raise ValueError(f"Expected integer between {lo} and {hi}")
    return value

def boolean(value):
    if type(value) is not bool:
        raise ValueError("Expected boolean")
    return value

def key_input(vk, down):
    # Windows distinguishes navigation-cluster and right-hand modifier keys.
    extended = vk in {33, 34, 35, 36, 37, 38, 39, 40, 45, 46, 163, 165}
    return KEYBDINPUT(wVk=vk, dwFlags=(1 if extended else 0) | (0 if down else 2))

def dispatch(msg, keys, buttons):
    kind = msg.get("type")
    if kind == "move":
        dx = integer(msg["dx"], -1000, 1000)
        dy = integer(msg["dy"], -1000, 1000)
        inject(mouse=MOUSEINPUT(dx=dx, dy=dy, dwFlags=MOVE))
    elif kind == "mouse_button":
        button = msg["button"]
        if button not in BUTTONS:
            raise ValueError("Unsupported mouse button")
        down = boolean(msg["down"])
        flag = BUTTONS[button][0 if down else 1]
        inject(mouse=MOUSEINPUT(dwFlags=flag))
        if down:
            buttons.add(button)
        else:
            buttons.discard(button)
    elif kind == "scroll":
        steps = integer(msg["steps"], -10, 10)
        inject(mouse=MOUSEINPUT(mouseData=(steps * 120) & 0xffffffff, dwFlags=WHEEL))
    elif kind == "key":
        vk = integer(msg["vk"], 1, 254)
        down = boolean(msg["down"])
        inject(key=key_input(vk, down))
        if down:
            keys.add(vk)
        else:
            keys.discard(vk)
    else:
        raise ValueError("Unsupported input event")

def release_all(keys, buttons):
    for vk in list(keys):
        try:
            inject(key=key_input(vk, False))
        except OSError:
            logging.exception("Failed releasing key %s", vk)
    for button in list(buttons):
        try:
            inject(mouse=MOUSEINPUT(dwFlags=BUTTONS[button][1]))
        except OSError:
            logging.exception("Failed releasing button %s", button)
    keys.clear()
    buttons.clear()

ACTIVE = asyncio.Lock()

async def handler(ws, pad=None):
    token = os.environ["AZO_TOKEN"]
    owns_input = False
    keys, buttons = set(), set()
    try:
        raw = await asyncio.wait_for(ws.recv(), timeout=10)
        hello = json.loads(raw)
        import hmac
        if not isinstance(hello, dict) or hello.get("type") != "hello" or not isinstance(hello.get("token"), str) or not hmac.compare_digest(hello["token"], token):
            await ws.close(code=1008, reason="Authentication failed")
            return
        if ACTIVE.locked():
            await ws.close(code=1013, reason="PC already in use")
            return
        await ACTIVE.acquire()
        owns_input = True
        logging.info("Authenticated client connected")
        await ws.send(json.dumps({"type": "ready", "protocol": 1, "gamepad": pad is not None}))
        async for raw in ws:
            try:
                msg = json.loads(raw)
                if not isinstance(msg, dict):
                    raise ValueError("Expected JSON object")
                if msg.get("type") == "ping":
                    await ws.send('{"type":"pong"}')
                elif msg.get("type") == "gamepad" and pad is not None:
                    from gamepad import update
                    update(pad, msg)
                else:
                    dispatch(msg, keys, buttons)
            except (ValueError, KeyError, TypeError, OSError, json.JSONDecodeError) as exc:
                await ws.send(json.dumps({"type": "error", "message": str(exc)}))
    except (ConnectionClosed, TimeoutError, ValueError, json.JSONDecodeError):
        pass
    finally:
        release_all(keys, buttons)
        if owns_input:
            try:
                if pad is not None:
                    pad.reset()
                    pad.update()
            finally:
                ACTIVE.release()
        logging.info("Client disconnected")

async def main(tls=None, pad=None):
    if USER32 is None:
        raise SystemExit("The input receiver requires Windows.")
    token = os.environ.get("AZO_TOKEN", "")
    if len(token) < 24:
        raise SystemExit("Set AZO_TOKEN to a random secret of at least 24 characters.")
    host = os.environ.get("AZO_HOST", "127.0.0.1")
    port = int(os.environ.get("AZO_PORT", "8765"))
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    if tls is None:
        logging.warning("EXPERIMENTAL: plain WebSocket transport, use trusted networks only")
    async with serve(lambda ws: handler(ws, pad), host, port, ssl=tls, max_size=4096, max_queue=16, ping_interval=20, ping_timeout=20):
        logging.info("Azo Connect listening on %s:%d (press Ctrl+C to quit)", host, port)
        await asyncio.Future()

if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        pass
