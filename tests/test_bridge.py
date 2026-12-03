import asyncio
import base64
import ipaddress
import json
from pathlib import Path
import os
import ssl
import sys
import tempfile
import types
import unittest
from unittest.mock import Mock, patch

from cryptography import x509
from cryptography.hazmat.primitives import serialization
from websockets.asyncio.client import connect
from websockets.asyncio.server import serve
from websockets.exceptions import ConnectionClosedError

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "desktop"))
import agent
from start_bridge import identity


class BridgeTest(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        root = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.address = ipaddress.IPv4Address("127.0.0.1")
        profile, self.token, context = identity(root, self.address, 8765)
        data = json.loads(profile.read_text())
        self.assertEqual(identity(root, self.address, 8765)[1], self.token)
        cert = x509.load_der_x509_certificate(base64.b64decode(data["certificate"]))
        self.client = ssl.create_default_context(cadata=cert.public_bytes(serialization.Encoding.PEM).decode())
        self.enterContext(patch.dict(os.environ, AZO_TOKEN=self.token))
        self.inject = self.enterContext(patch.object(agent, "inject"))
        server = await self.enterAsyncContext(serve(agent.handler, "127.0.0.1", 0, ssl=context))
        self.url = f"wss://127.0.0.1:{server.sockets[0].getsockname()[1]}"

    async def attach(self, token):
        ws = await connect(self.url, ssl=self.client)
        self.addAsyncCleanup(ws.close)
        await ws.send(json.dumps({"type": "hello", "token": token}))
        return ws

    async def test_invalid_token(self):
        ws = await self.attach("incorrect")
        with self.assertRaises(ConnectionClosedError) as error:
            await ws.recv()
        self.assertEqual(error.exception.rcvd.code, 1008)
        self.inject.assert_not_called()

    async def test_untrusted_server(self):
        with self.assertRaises(ssl.SSLCertVerificationError):
            async with connect(self.url, ssl=ssl.create_default_context()):
                self.fail("Untrusted PC accepted")

    async def test_exclusive_session_hold_release_and_reconnect(self):
        ws = await self.attach(self.token)
        self.assertEqual(json.loads(await ws.recv())["type"], "ready")
        other = await self.attach(self.token)
        with self.assertRaises(ConnectionClosedError) as err:
            await other.recv()
        self.assertEqual(err.exception.rcvd.code, 1013)
        for event in ({"type": "key", "vk": 87, "down": True},
                      {"type": "mouse_button", "button": "left", "down": True},
                      {"type": "ping"}):
            await ws.send(json.dumps(event))
        self.assertEqual(json.loads(await ws.recv())["type"], "pong")
        ws.transport.abort()
        async with asyncio.timeout(3):
            while self.inject.call_count < 4:
                await asyncio.sleep(0.01)
        events = self.inject.call_args_list
        self.assertEqual([(events[i].kwargs["key"].wVk, events[i].kwargs["key"].dwFlags)
                          for i in (0, 2)], [(87, 0), (87, 2)])
        self.assertEqual([events[i].kwargs["mouse"].dwFlags for i in (1, 3)], [2, 4])
        next_ws = await self.attach(self.token)
        self.assertEqual(json.loads(await next_ws.recv())["type"], "ready")

class GamepadTest(unittest.TestCase):
    def test_snapshot_and_invalid_axis(self):
        from gamepad import update
        pad = Mock()
        backend = types.SimpleNamespace(XUSB_BUTTON=types.SimpleNamespace(XUSB_GAMEPAD_A=1))
        state = dict(buttons=["a"], lx=0, ly=-0.5, rx=0, ry=1, lt=0.1, rt=0.5)
        with patch.dict(sys.modules, vgamepad=backend):
            update(pad, state)
            pad.press_button.assert_called_once_with(1)
            pad.left_joystick_float.assert_called_once_with(0, -0.5)
            pad.right_trigger_float.assert_called_once_with(0.5)
            pad.update.assert_called_once()
            with self.assertRaises(ValueError):
                update(pad, {**state, "lt": -1})
            pad.reset.assert_called_once()

    def test_extended_key_release_matches_press(self):
        for vk in (37, 46, 163, 165):
            self.assertEqual(agent.key_input(vk, True).dwFlags, 1)
            self.assertEqual(agent.key_input(vk, False).dwFlags, 3)
