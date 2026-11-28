import json
from pathlib import Path
import tempfile
import unittest

from scripts.ci.prepare_api36_emulator_avd import AvdPreparationError, prepare_avd


CONFIG = """hw.cpu.ncore=4
hw.ramSize=4096
hw.heapSize=512
vm.heapSize=512
hw.cpu.arch=x86_64
image.sysdir.1=system-images/android-36/google_apis/x86_64/
"""


class Api36AvdPreparationTest(unittest.TestCase):
    def test_validates_config_and_preserves_then_removes_stale_qemu_profile(self):
        with tempfile.TemporaryDirectory() as root:
            root = Path(root)
            avd = root / "test.avd"
            evidence = root / "evidence"
            avd.mkdir()
            (avd / "config.ini").write_text(CONFIG, encoding="utf-8")
            stale = "hw.ramSize=4096\nvm.heapSize=576M\n"
            (avd / "hardware-qemu.ini").write_text(stale, encoding="utf-8")

            result = prepare_avd(avd, evidence)

            self.assertFalse((avd / "hardware-qemu.ini").exists())
            self.assertEqual(
                stale,
                (evidence / "avd-hardware-qemu-before-launch.ini").read_text(
                    encoding="utf-8"
                ),
            )
            self.assertEqual("PRELAUNCH_AVD_CONFIG_VALIDATED", result["status"])
            self.assertEqual(
                "STRICT_512_MIB_REQUIRED", result["effective_heap_post_boot_gate"]
            )
            report = json.loads(
                (evidence / "avd-prelaunch-report.json").read_text(encoding="utf-8")
            )
            self.assertEqual(result, report)
            self.assertEqual(64, len(result["stale_hardware_qemu_ini_sha256"]))

    def test_invalid_frozen_config_does_not_delete_generated_profile(self):
        with tempfile.TemporaryDirectory() as root:
            root = Path(root)
            avd = root / "test.avd"
            evidence = root / "evidence"
            avd.mkdir()
            (avd / "config.ini").write_text(
                CONFIG.replace("vm.heapSize=512", "vm.heapSize=576"),
                encoding="utf-8",
            )
            profile = avd / "hardware-qemu.ini"
            profile.write_text("vm.heapSize=576M\n", encoding="utf-8")

            with self.assertRaisesRegex(AvdPreparationError, "vm.heapSize"):
                prepare_avd(avd, evidence)

            self.assertTrue(profile.exists())
            self.assertFalse(evidence.exists())

    def test_absent_generated_profile_is_a_valid_clean_start(self):
        with tempfile.TemporaryDirectory() as root:
            root = Path(root)
            avd = root / "test.avd"
            evidence = root / "evidence"
            avd.mkdir()
            (avd / "config.ini").write_text(CONFIG, encoding="utf-8")

            result = prepare_avd(avd, evidence)

            self.assertFalse(result["stale_hardware_qemu_ini_found"])
            self.assertIsNone(result["stale_hardware_qemu_ini_sha256"])
            self.assertIsNone(result["stale_hardware_qemu_ini_evidence"])

    def test_rejects_conflicting_duplicate_heap_settings(self):
        with tempfile.TemporaryDirectory() as root:
            root = Path(root)
            avd = root / "test.avd"
            avd.mkdir()
            (avd / "config.ini").write_text(
                CONFIG.replace("vm.heapSize=512", "vm.heapSize=512\nvm.heapSize=576"),
                encoding="utf-8",
            )

            with self.assertRaisesRegex(AvdPreparationError, "vm.heapSize"):
                prepare_avd(avd, root / "evidence")


if __name__ == "__main__":
    unittest.main()
