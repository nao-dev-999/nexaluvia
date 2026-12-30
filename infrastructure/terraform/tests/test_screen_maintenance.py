import importlib.util
from pathlib import Path
import unittest
from unittest.mock import Mock

path = Path(__file__).resolve().parents[1] / "modules/lambda/lambda/screen_maintenance.py"
spec = importlib.util.spec_from_file_location("screen_maintenance", path)
maintenance = importlib.util.module_from_spec(spec)
spec.loader.exec_module(maintenance)


class ScreenMaintenanceTest(unittest.TestCase):
    def test_boolean_only(self):
        self.assertTrue(maintenance.validate({"enabled": True}))
        self.assertFalse(maintenance.validate({"enabled": False}))
        for invalid in [{}, {"enabled": "true"}, {"enabled": 1}, {"enabled": True, "key": "other"}]:
            with self.assertRaises(ValueError):
                maintenance.validate(invalid)

    def test_resp_encoding_handles_non_ascii_and_newline(self):
        stream = Mock()
        stream.readline.return_value = b"+OK\r\n"
        maintenance.command(stream, "AUTH", "user", "a\r\nあ")
        self.assertEqual(stream.write.call_args.args[0],
                         b"*3\r\n$4\r\nAUTH\r\n$4\r\nuser\r\n$6\r\na\r\n" + "あ".encode() + b"\r\n")
        stream.flush.assert_called_once()

    def test_redis_error_is_not_disclosed(self):
        stream = Mock()
        stream.readline.return_value = b"-ERR private data\r\n"
        with self.assertRaisesRegex(RuntimeError, "^Redis maintenance operation failed$"):
            maintenance.command(stream, "SET", maintenance.KEY, "1")
