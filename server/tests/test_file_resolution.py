from __future__ import annotations

import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

SERVER_DIR = Path(__file__).resolve().parents[1]
if str(SERVER_DIR) not in sys.path:
    sys.path.insert(0, str(SERVER_DIR))

from agy_gateway.config import GatewayConfig, set_config
from agy_gateway.workspace import (
    _normalize_requested_file_path,
    resolve_downloadable_file,
    resolve_project_file_smart,
)


class FileResolutionTest(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)
        self._home_patch = mock.patch.dict(os.environ, {"HOME": str(self.root)})
        self._home_patch.start()
        self.ws = self.root / "projects"
        self.ws.mkdir(parents=True)
        self.cfg = GatewayConfig(workspace_root=str(self.ws))
        set_config(self.cfg)

        # Create realistic multi-project workspace
        self.lab = self.ws / "riscv-lab"
        self.bench = self.ws / "riscv-bench"
        (self.lab / "docs").mkdir(parents=True)
        (self.lab / "src").mkdir(parents=True)
        (self.bench / "src").mkdir(parents=True)

        self.pptx = self.lab / "docs" / "12月22日.pptx"
        self.pptx.write_bytes(b"PK\x03\x04dummy-pptx")
        self.hash_doc = self.lab / "docs" / "c#_guide.md"
        self.hash_doc.write_text("# C# Guide\n", encoding="utf-8")
        self.lab_readme = self.lab / "README.md"
        self.lab_readme.write_text("lab readme\n", encoding="utf-8")

        self.bench_readme = self.bench / "README.md"
        self.bench_readme.write_text("bench readme\n", encoding="utf-8")
        self.bench_alu = self.bench / "src" / "alu.v"
        self.bench_alu.write_text("module alu; endmodule\n", encoding="utf-8")
        self.bench_main = self.bench / "src" / "main.py"
        self.bench_main.write_text("print('bench')\n", encoding="utf-8")
        self.bench_gitignore = self.bench / ".gitignore"
        self.bench_gitignore.write_text("*.log\n", encoding="utf-8")

        # Uploads, cloud notes, and desktop mirror brain artifact
        self.upload_img = self.cfg.uploads_dir / "1797786336_8d0b80_gallery.jpg"
        self.upload_img.write_bytes(b"\xff\xd8\xff\xe0jpeg")
        self.cloud_note = self.cfg.cloud_notes_dir / "meeting.md"
        self.cloud_note.write_text("notes\n", encoding="utf-8")
        self.brain_walkthrough = self.cfg.desktop_mirror_dir / "brain" / "conv-123" / "walkthrough.md"
        self.brain_walkthrough.parent.mkdir(parents=True)
        self.brain_walkthrough.write_text("# Walkthrough\n", encoding="utf-8")

        # Blocked sensitive files and external file
        (self.lab / ".env").write_text("SECRET=1\n", encoding="utf-8")
        (self.lab / "private.pem").write_text("KEY\n", encoding="utf-8")
        (self.lab / ".git").mkdir()
        (self.lab / ".git" / "config").write_text("[core]\n", encoding="utf-8")
        self.outside_secret = self.root / "outside_secret.txt"
        self.outside_secret.write_text("nope\n", encoding="utf-8")
        self.escape_symlink = self.lab / "escape.txt"
        os.symlink(self.outside_secret, self.escape_symlink)

    def tearDown(self) -> None:
        self._home_patch.stop()
        self._tmp.cleanup()

    def test_windows_file_uri_maps_to_linux_workspace(self) -> None:
        cases = [
            "file:///D:/AntigravityProjects/riscv-lab/docs/12月22日.pptx",
            "file:///D:/AntigravityProjects/riscv-lab/docs/12%E6%9C%8822%E6%97%A5.pptx",
            "file://D:/AntigravityProjects/riscv-lab/docs/12月22日.pptx",
            "file://localhost/D:/AntigravityProjects/riscv-lab/docs/12月22日.pptx",
            r"file:///D:\AntigravityProjects\riscv-lab\docs\12月22日.pptx",
            r"D:\AntigravityProjects\riscv-lab\docs\12月22日.pptx",
            "D:/AntigravityProjects/riscv-lab/docs/12月22日.pptx",
            # Arbitrary root directory name (dynamic project name match)
            "file:///E:/CustomWork/riscv-lab/docs/12月22日.pptx",
            "file:///Users/alice/code/riscv-lab/docs/12月22日.pptx",
            # Case mismatch between Windows and Linux
            "file:///D:/AntigravityProjects/RISCV-LAB/Docs/12月22日.pptx",
        ]
        for raw in cases:
            with self.subTest(raw=raw):
                target, rel = resolve_downloadable_file(raw, project_name="riscv-bench")
                self.assertEqual(target, self.pptx.resolve())
                self.assertEqual(rel, "riscv-lab/docs/12月22日.pptx")

    def test_line_anchors_and_encoded_hash(self) -> None:
        for raw in (
            f"file://{self.bench_alu.as_posix()}#L10-L20",
            f"{self.bench_alu.as_posix()}:42",
            f"{self.bench_alu.as_posix()}:42-50",
            f"{self.bench_alu.as_posix()}:42:8",
            "file:///D:/AntigravityProjects/riscv-bench/src/alu.v#L1-L5",
            r"D:\AntigravityProjects\riscv-bench\src\alu.v:12:4",
        ):
            with self.subTest(raw=raw):
                target, rel = resolve_project_file_smart(self.bench, raw)
                self.assertEqual(target, self.bench_alu.resolve())
                self.assertEqual(rel, "src/alu.v")

        target, rel = resolve_downloadable_file(
            "file:///D:/AntigravityProjects/riscv-lab/docs/c%23_guide.md#L10",
            project_name="riscv-bench",
        )
        self.assertEqual(target, self.hash_doc.resolve())
        self.assertEqual(rel, "riscv-lab/docs/c#_guide.md")

    def test_cross_project_does_not_resolve_wrong_project_file(self) -> None:
        # Active project is riscv-bench, link explicitly points to riscv-lab/README.md
        raw = "file:///D:/AntigravityProjects/riscv-lab/README.md"
        proj_target, _ = resolve_project_file_smart(self.bench, raw)
        self.assertIsNone(proj_target)

        dl_target, dl_rel = resolve_downloadable_file(raw, project_name="riscv-bench")
        self.assertEqual(dl_target, self.lab_readme.resolve())
        self.assertEqual(dl_rel, "riscv-lab/README.md")

        # Missing file in an existing project must NOT silently resolve to another project's file
        missing_in_lab = "file:///D:/AntigravityProjects/riscv-lab/src/main.py"
        dl_missing, _ = resolve_downloadable_file(missing_in_lab, project_name="riscv-bench")
        self.assertIsNone(dl_missing)

    def test_relative_and_bare_cross_project_lookup(self) -> None:
        for raw in ("docs/12月22日.pptx", "12月22日.pptx", "riscv-lab/docs/12月22日.pptx"):
            with self.subTest(raw=raw):
                target, rel = resolve_downloadable_file(raw, project_name="riscv-bench")
                self.assertEqual(target, self.pptx.resolve())
                self.assertEqual(rel, "riscv-lab/docs/12月22日.pptx")

    def test_dotfiles_uploads_sync_and_brain_artifacts(self) -> None:
        # Dotfile preserved (not stripped by lstrip("./"))
        t_git, r_git = resolve_project_file_smart(self.bench, ".gitignore")
        self.assertEqual(t_git, self.bench_gitignore.resolve())
        self.assertEqual(r_git, ".gitignore")

        # Windows upload path maps to Linux uploads_dir
        t_up, r_up = resolve_downloadable_file(
            "file:///D:/AntigravityProjects/.agy-sync/uploads/1797786336_8d0b80_gallery.jpg",
            project_name="riscv-bench",
        )
        self.assertEqual(t_up, self.upload_img.resolve())
        self.assertEqual(r_up, ".agy-sync/uploads/1797786336_8d0b80_gallery.jpg")

        # Cloud note in .agy-sync
        t_note, _ = resolve_downloadable_file(
            r"D:\AntigravityProjects\.agy-sync\cloud_notes\meeting.md",
            project_name="riscv-bench",
        )
        self.assertEqual(t_note, self.cloud_note.resolve())

        # Desktop brain artifact mirrored under desktop_mirror/brain/
        t_brain, r_brain = resolve_downloadable_file(
            "file:///C:/Users/YQ/.gemini/antigravity/brain/conv-123/walkthrough.md",
            project_name="riscv-bench",
        )
        self.assertEqual(t_brain, self.brain_walkthrough.resolve())
        self.assertEqual(r_brain, "walkthrough.md")

    def test_security_blocks_traversal_symlinks_and_secrets(self) -> None:
        blocked = [
            "../../outside_secret.txt",
            f"file://{self.outside_secret.as_posix()}",
            "file:///D:/AntigravityProjects/../../etc/passwd",
            "file:///D:/AntigravityProjects/riscv-lab/.env",
            "file:///D:/AntigravityProjects/riscv-lab/private.pem",
            "file:///D:/AntigravityProjects/riscv-lab/.git/config",
            "file:///D:/AntigravityProjects/riscv-lab/escape.txt",
        ]
        for raw in blocked:
            with self.subTest(raw=raw):
                target, _ = resolve_downloadable_file(raw, project_name="riscv-lab")
                self.assertIsNone(target)

    def test_normalize_preserves_windows_drive(self) -> None:
        self.assertEqual(
            _normalize_requested_file_path("file://D:/AntigravityProjects/a.pptx"),
            "D:/AntigravityProjects/a.pptx",
        )


if __name__ == "__main__":
    unittest.main()
