"""Offline checks. No emulator, Android SDK or browser is used."""

import http.client
import json
import re
import socket
import struct
import subprocess
import threading
import unittest
from unittest.mock import Mock, patch

import preview


class GuardTests(unittest.TestCase):
    def test_only_explicit_dedicated_emulators(self):
        preview.device_guard("emulator-5580", "LiquidDroidPreview")
        for serial, avd in [
            ("emulator-5554", "LiquidDroidPreview"),
            ("emulator-5557", "LiquidDroidPreview"),
            ("emulator-5580", "Pixel_API_37"),
            ("emulator-5580", "LiquidDroid;reboot"),
            ("10.0.0.1:5580", "LiquidDroidPreview"),
            ("physical-serial", "LiquidDroidPreview"),
            ("", ""),
        ]:
            with self.subTest(serial=serial, avd=avd), self.assertRaises(preview.BridgeError):
                preview.device_guard(serial, avd)

    @patch("preview.shutil.which", return_value="/mock/adb")
    @patch("preview.subprocess.run")
    def test_start_requires_exact_avd_emulator_and_sdk(self, run, _which):
        def launch(replies):
            run.reset_mock()
            run.side_effect = [subprocess.CompletedProcess([], 0, stdout=s) for s in replies]
            preview.start_preview("emulator-5580", "LiquidDroidPreview", "dock", "0"*64)

        for replies in [["Other\nOK"], ["LiquidDroidPreview", "0", "0"], ["LiquidDroidPreview", "1", "30"]]:
            with self.assertRaises(preview.BridgeError):
                launch(replies)
            self.assertFalse(any("start" in c.args[0] for c in run.call_args_list))
        self.assertIsNone(launch(["LiquidDroidPreview\nOK", "1", "31", "Status: ok"]))
        for call in run.call_args_list:
            args = call.args[0]
            self.assertEqual(args[:7], ["/mock/adb", "-H", "127.0.0.1", "-P", "5037", "-s", "emulator-5580"])
            self.assertFalse(call.kwargs.get("shell"))
        self.assertEqual(run.call_args.args[0][7:], [
            "shell", "am", "start", "-W", "-n", "dev.liquiddroid.preview/.PreviewActivity",
            "-a", "android.intent.action.VIEW", "-d", "liquiddroid-preview://component/dock",
            "--es", "dev.liquiddroid.preview.BRIDGE", "0"*64,
        ])

    def test_catalog_matches_every_id_once(self):
        source = preview.STATIC["/showcase.mjs"][1].read_text()
        ids = re.findall(r"^  \w+\('([\w-]+)'", source, re.M)
        self.assertEqual(len(ids), 51)
        self.assertEqual(sorted(ids), sorted(preview.IDS))
        for name in ids:
            packet = preview.encode({"action": "open", "id": name})
            self.assertEqual(packet, bytes([6, 0, len(name)]) + name.encode())

    def test_no_shell_paths_or_out_of_bounds_touches(self):
        for item in [None, [], 1, {"action": "shell"}, {"action": "frame", "other": 1},
                     {"action": "open", "id": "../dock"}, {"action": "open", "id": "dock; exit"},
                     {"action": "open", "id": []}, {"action": "tap", "x": .5, "y": .5}]:
            with self.assertRaises(ValueError):
                preview.encode(item)
        for value in [True, False, float("nan"), float("inf"), -1, 1.01, "1", None]:
            with self.assertRaises(ValueError):
                preview.encode({"action": "move", "x": .5, "y": value})
        for action, op in preview.TOUCH.items():
            self.assertEqual(preview.encode({"action": action, "x": 0, "y": .85}), struct.pack(">Bff", op, 0, .85))

    def test_private_adb_transport_and_authentication(self):
        stream = Mock()
        stream.recv.side_effect = [b"OK", b"AY", b"OKAY", bytes(4)]
        with patch("preview.socket.create_connection", return_value=stream) as create:
            self.assertIs(preview.connect("emulator-5580", "b"*64), stream)
        create.assert_called_once_with(("127.0.0.1", 5037), timeout=3)
        first, second, auth = [c.args[0] for c in stream.sendall.call_args_list]
        for packet, payload in [(first, b"host:transport:emulator-5580"),
                                (second, b"localabstract:liquiddroid-preview-" + b"b"*16)]:
            self.assertEqual(int(packet[:4], 16), len(payload))
            self.assertEqual(packet[4:], payload)
        self.assertEqual(auth, b"b"*64)

    def test_bad_size_and_lost_focus_never_return_a_frame(self):
        client, app = socket.socketpair()
        with client, app:
            session = preview.Session(client)
            app.sendall(struct.pack(">ii", -1, 2_000_001))
            self.assertIsNone(session.send(b"\x01"))
            with self.assertRaises(preview.BridgeError):
                session.send(b"\x01")
            self.assertTrue(session.closed)


class BrowserProtocolTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.session = Mock()
        cls.server = preview.Viewer(cls.session, "dock")
        cls.worker = threading.Thread(target=cls.server.serve_forever, args=(.03,), daemon=True)
        cls.worker.start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()
        cls.worker.join(timeout=1)

    def setUp(self):
        self.server.component = "dock"
        self.session.reset_mock()
        self.session.send.side_effect = None
        self.session.send.return_value = b""
        self.headers = {"Host": self.server.host, "Origin": self.server.origin, "Content-Type": "application/json",
                        "Sec-Fetch-Site": "same-origin", "X-Preview-Key": self.server.token}

    def request(self, payload=None, headers=None, path="/session", method="POST"):
        conn = http.client.HTTPConnection(*self.server.server_address, timeout=2)
        try:
            raw = None if payload is None else json.dumps(payload)
            conn.request(method, path, body=raw, headers=self.headers if headers is None else headers)
            response = conn.getresponse()
            return response.status, response.read(), response.headers
        finally:
            conn.close()

    def test_public_ui_never_contains_session_credentials_or_app_data(self):
        self.assertEqual(self.server.server_address[0], "127.0.0.1")
        for path in preview.STATIC:
            status, body, headers = self.request(headers={}, path=path, method="GET")
            self.assertEqual(status, 200)
            self.assertNotIn(self.server.token.encode(), body)
            self.assertIn("frame-ancestors 'none'", headers["Content-Security-Policy"])
            self.assertEqual(headers["Cache-Control"], "no-store")
        for path in ["/session", "/preview.py", "/../showcase.mjs", "/catalog.mjs"]:
            self.assertEqual(self.request(headers={}, path=path, method="GET")[0], 404)
        self.session.send.assert_not_called()

    def test_mismatched_host_origin_or_key_blocked(self):
        for field, value in [("Host", "attacker.invalid"), ("Origin", "null"), ("Origin", "https://example.com"),
                             ("Sec-Fetch-Site", "cross-site"), ("X-Preview-Key", "a"*64),
                             ("Content-Type", "text/plain")]:
            with self.subTest(field=field):
                headers = dict(self.headers, **{field: value})
                self.assertEqual(self.request({"action": "frame"}, headers)[0], 403)
                headers.pop(field)
                if field not in ["Host", "Sec-Fetch-Site"]:
                    self.assertEqual(self.request({"action": "frame"}, headers)[0], 403)
        self.session.send.assert_not_called()

    def test_invalid_payload_and_oversized_input_blocked(self):
        for invalid in [{"action": "open", "id": "a"*260}, {"action": "command", "args": "anything"},
                        {"action": "open", "id": None}, {"action": "up", "x": 1.1, "y": 0}]:
            self.assertEqual(self.request(invalid)[0], 400)
        self.session.send.assert_not_called()

    def test_gesture_stream_component_selection_and_pause(self):
        self.assertEqual(self.request({"action": "selected"})[1], b"dock")
        for action in ("down", "move", "up"):
            self.assertEqual(self.request({"action": action, "x": .25, "y": .5})[0], 204)
        self.assertEqual(self.request({"action": "open", "id": "calendar"})[0], 204)
        self.assertEqual(self.request({"action": "selected"})[1], b"calendar")
        self.session.send.return_value = b"mock jpeg"
        code, body, headers = self.request({"action": "frame"})
        self.assertEqual((code, body, headers["Content-Type"]), (200, b"mock jpeg", "image/jpeg"))
        self.session.send.return_value = None
        self.assertEqual(self.request({"action": "frame"})[:2], (409, b""))
        self.assertEqual(self.request({"action": "open", "id": "switch"})[0], 409)
        self.assertEqual(self.request({"action": "selected"})[1], b"calendar")
        self.session.send.side_effect = preview.BridgeError("offline")
        self.assertEqual(self.request({"action": "frame"})[:2], (503, b""))


if __name__ == "__main__":
    unittest.main()
