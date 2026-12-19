import contextlib
import io
from pathlib import Path
import tempfile
import os
import unittest
from unittest.mock import patch
from types import SimpleNamespace
import storage_guard as guard


class StorageGuardTest(unittest.TestCase):
    def test_windows_mount_conversion(self):
        self.assertEqual(guard.windows_path(Path("/mnt/d/GitHub/CyIME")), "D:/GitHub/CyIME")
        with self.assertRaises(ValueError):
            guard.windows_path(Path("/home/user"))

    def test_hardlinks_count_once(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "a").write_bytes(b"x" * 1024)
            os.link(root / "a", root / "b")
            self.assertEqual(guard.allocated_inputs([root]), 1024)

    def test_low_space_stops_before_tree_scan(self):
        with patch.object(guard.Path, "exists", return_value=True), \
             patch.object(guard.shutil, "disk_usage", return_value=SimpleNamespace(free=30*guard.GIB)), \
             patch.object(guard, "allocated_inputs") as scan:
            with self.assertRaisesRegex(ValueError, "must retain"):
                guard.check_storage(Path(__file__).resolve().parents[1])
            scan.assert_not_called()

    def test_generated_budget_accepts_exact_limit_and_rejects_one_more_byte(self):
        repo = Path(__file__).resolve().parents[1]
        limit = 155 * guard.GIB
        with patch.object(guard.Path, "exists", return_value=True), \
             patch.object(guard.shutil, "disk_usage", return_value=SimpleNamespace(free=1000*guard.GIB)), \
             patch.object(guard, "allocated_inputs") as scan, \
             contextlib.redirect_stdout(io.StringIO()):
            scan.return_value = limit
            self.assertEqual(guard.check_storage(repo), limit)
            scan.return_value = limit + 1
            with self.assertRaisesRegex(ValueError, "limit is 160"):
                guard.check_storage(repo)

    def test_existing_drive_reserve_has_an_exact_byte_boundary(self):
        repo = Path(__file__).resolve().parents[1]
        for letter, floor in (("c", 40), ("d", 100)):
            target = Path(f"{letter.upper()}:/") if os.name == "nt" else Path(f"/mnt/{letter}")
            for delta, rejected in ((0, False), (-1, True)):
                with self.subTest(letter=letter, delta=delta):
                    free = (floor + 5) * guard.GIB + delta
                    with patch.object(guard.Path, "exists", autospec=True, side_effect=lambda p: p == target), \
                         patch.object(guard.shutil, "disk_usage", return_value=SimpleNamespace(free=free)) as usage, \
                         patch.object(guard, "allocated_inputs", return_value=0) as scan, \
                         contextlib.redirect_stdout(io.StringIO()):
                        if rejected:
                            with self.assertRaisesRegex(ValueError, "must retain"):
                                guard.check_storage(repo)
                            scan.assert_not_called()
                        else:
                            self.assertEqual(guard.check_storage(repo), 0)
                            scan.assert_called_once()
                        usage.assert_called_once_with(target)

    def test_windows_mount_conversion_supports_multiple_drive_letters(self):
        for source, expected in (
            ("/mnt/c/Work/a", "C:/Work/a"),
            ("/mnt/d/GitHub/CyIME", "D:/GitHub/CyIME"),
            ("/mnt/e/个人目录/a", "E:/个人目录/a"),
            ("/mnt/z/folder with spaces/a", "Z:/folder with spaces/a"),
        ):
            with self.subTest(source=source):
                self.assertEqual(guard.windows_path(Path(source)), expected)
        for invalid in ("/home/user", "/mnt/12/example", "/mnt/xx/example", "/mnt/1/example"):
            with self.subTest(invalid=invalid):
                with self.assertRaises(ValueError):
                    guard.windows_path(Path(invalid))

    def test_budget_reserves_next_task(self):
        with patch.object(guard.shutil, "disk_usage", return_value=SimpleNamespace(free=1000*guard.GIB)), patch.object(guard, "allocated_inputs", return_value=156*guard.GIB):
            with self.assertRaisesRegex(ValueError, "limit is 160"):
                guard.check_storage(Path(__file__).resolve().parents[1])

    def test_within_budget(self):
        with patch.object(guard.shutil, "disk_usage", return_value=SimpleNamespace(free=1000*guard.GIB)), patch.object(guard, "allocated_inputs", return_value=100*guard.GIB), contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(guard.check_storage(Path(__file__).resolve().parents[1]), 100*guard.GIB)


if __name__ == "__main__":
    unittest.main()
