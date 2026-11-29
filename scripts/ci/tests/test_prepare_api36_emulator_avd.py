import json
from pathlib import Path
import tempfile
import unittest

from scripts.ci.prepare_api36_emulator_avd import (
    AvdPreparationError,
    prepare_avd,
)


SOURCE_SHA = "a" * 40
VERSION = "Android emulator version 37.3.10.0 (build_id 16970787)\n"
CONFIG = """hw.cpu.ncore=4
hw.ramSize=4096M
hw.cpu.arch=x86_64
image.sysdir.1=system-images/android-36/google_apis/x86_64/
"""


def prepare(root: Path, config: str = CONFIG, **kwargs):
    avd = root / "test.avd"
    evidence = root / "evidence"
    avd.mkdir()
    (avd / "config.ini").write_text(config, encoding="utf-8")
    return avd, evidence, prepare_avd(
        avd,
        evidence,
        source_sha=SOURCE_SHA,
        emulator_version_output=VERSION,
        os_release={"ID": "ubuntu", "VERSION_ID": "24.04"},
        **kwargs,
    )


class Api36AvdPreparationTest(unittest.TestCase):
    def test_adds_requested_vm_heap_and_records_exact_fresh_avd_inputs(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd, evidence, report = prepare(root)

            config = (avd / "config.ini").read_text(encoding="utf-8")
            self.assertIn("vm.heapSize=512\n", config)
            self.assertNotIn("hw.heapSize", config)
            self.assertFalse((avd / "hardware-qemu.ini").exists())
            self.assertEqual("PRELAUNCH_CONFIG_PASS", report["status"])
            self.assertEqual("API36_RESOURCE_CONTRACT_V3_4", report["contract_version"])
            self.assertEqual(SOURCE_SHA, report["source_sha"])
            self.assertEqual("ubuntu-24.04", report["runner"])
            self.assertEqual("37.3.10.0", report["emulator_version"])
            self.assertEqual("16970787", report["emulator_build_id"])
            self.assertEqual(512, report["requested_vm_heap_mb"])
            self.assertEqual("NOT_YET_RUN", report["resource_gate"])
            self.assertEqual(
                config,
                (evidence / "avd-config-before-launch.txt").read_text(encoding="utf-8"),
            )
            self.assertEqual(
                report,
                json.loads((evidence / "avd-prelaunch-report.json").read_text()),
            )

    def test_accepts_runner_ram_unit_and_existing_matching_vm_request(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd, _, report = prepare(root, CONFIG + "vm.heapSize=512\n")
            self.assertIn("hw.ramSize=4096M", (avd / "config.ini").read_text())
            self.assertEqual(4096, report["config_values"]["hw.ramSize"])

    def test_never_deletes_or_rewrites_a_preexisting_effective_profile(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd = root / "test.avd"
            evidence = root / "evidence"
            avd.mkdir()
            (avd / "config.ini").write_text(CONFIG, encoding="utf-8")
            profile = avd / "hardware-qemu.ini"
            profile.write_text("hw.ramSize=4096\nvm.heapSize=576M\n", encoding="utf-8")

            with self.assertRaisesRegex(AvdPreparationError, "already exists"):
                prepare_avd(
                    avd,
                    evidence,
                    source_sha=SOURCE_SHA,
                    emulator_version_output=VERSION,
                    os_release={"ID": "ubuntu", "VERSION_ID": "24.04"},
                )
            self.assertEqual("hw.ramSize=4096\nvm.heapSize=576M\n", profile.read_text())

    def test_rejects_unsupported_hw_heap_size(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(AvdPreparationError, "unsupported config hw.heapSize"):
                prepare(Path(directory), CONFIG + "hw.heapSize=512\n")

    def test_rejects_duplicate_requested_vm_heap(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(AvdPreparationError, "duplicate config vm.heapSize"):
                prepare(Path(directory), CONFIG + "vm.heapSize=512\nvm.heapSize=576\n")

    def test_rejects_conflicting_requested_heap_and_does_not_normalize_it(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(AvdPreparationError, "conflicting config vm.heapSize"):
                prepare(Path(directory), CONFIG + "vm.heapSize=576\n")

    def test_rejects_non_pinned_emulator_build(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd = root / "test.avd"
            avd.mkdir()
            (avd / "config.ini").write_text(CONFIG, encoding="utf-8")
            with self.assertRaisesRegex(AvdPreparationError, "build_id=123 expected=16970787"):
                prepare_avd(
                    avd,
                    root / "evidence",
                    source_sha=SOURCE_SHA,
                    emulator_version_output="Android emulator version 37.3.10.0 (build_id 123)",
                    os_release={"ID": "ubuntu", "VERSION_ID": "24.04"},
                )

    def test_rejects_runner_other_than_ubuntu_24_04(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd = root / "test.avd"
            avd.mkdir()
            (avd / "config.ini").write_text(CONFIG, encoding="utf-8")
            with self.assertRaisesRegex(AvdPreparationError, "ubuntu-22.04"):
                prepare_avd(
                    avd,
                    root / "evidence",
                    source_sha=SOURCE_SHA,
                    emulator_version_output=VERSION,
                    os_release={"ID": "ubuntu", "VERSION_ID": "22.04"},
                )

    def test_rejects_non_api36_or_non_x86_64_system_image(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(AvdPreparationError, "image.sysdir.1"):
                prepare(Path(directory), CONFIG.replace("android-36", "android-35"))


if __name__ == "__main__":
    unittest.main()
