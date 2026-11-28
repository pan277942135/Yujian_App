#!/usr/bin/env python3
"""Validate API 36 AVD inputs and discard a stale generated QEMU profile.

The emulator runner invokes this from its pre-emulator-launch hook, after it
has created/configured the AVD and immediately before starting the emulator.
The emulator then regenerates hardware-qemu.ini from config.ini. The later
post-boot resource gate remains authoritative for the effective values.
"""

from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import re
import sys
from datetime import datetime, timezone


EVIDENCE_DIR = Path("evidence/runtime/recognition-result-api36")
EXPECTED_MB = {
    "hw.ramSize": 4096,
    "hw.heapSize": 512,
    "vm.heapSize": 512,
}


class AvdPreparationError(ValueError):
    pass


def _read_ini(path: Path) -> dict[str, list[str]]:
    values: dict[str, list[str]] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith(("#", ";")):
            continue
        key, sep, value = stripped.partition("=")
        if sep:
            values.setdefault(key.strip(), []).append(value.strip())
    return values


def _mb(value: str) -> int:
    match = re.fullmatch(r"(?i)\s*(\d+)\s*(?:m|mb)?\s*", value)
    if not match:
        raise AvdPreparationError(f"invalid memory value: {value!r}")
    return int(match.group(1))


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def _validate_config(config: dict[str, list[str]]) -> dict[str, list[str]]:
    failures: list[str] = []
    observed: dict[str, list[str]] = {}

    for key, expected in {"hw.cpu.ncore": 4, **EXPECTED_MB}.items():
        values = config.get(key, [])
        observed[key] = values
        if not values:
            failures.append(f"config {key}=MISSING")
            continue
        try:
            actual = [_mb(value) for value in values]
        except AvdPreparationError:
            failures.append(f"config {key} has invalid value(s) {values}")
            continue
        if any(value != expected for value in actual):
            failures.append(f"config {key}={values} expected={expected}")

    for key, expected in {
        "hw.cpu.arch": "x86_64",
    }.items():
        values = config.get(key, [])
        observed[key] = values
        if not values or any(value.lower() != expected for value in values):
            failures.append(f"config {key}={values or 'MISSING'} expected={expected}")

    image_values = config.get("image.sysdir.1", [])
    observed["image.sysdir.1"] = image_values
    if not image_values or any(
        not value.replace("\\", "/").rstrip("/").endswith(
            "system-images/android-36/google_apis/x86_64"
        )
        for value in image_values
    ):
        failures.append(
            "config image.sysdir.1="
            f"{image_values or 'MISSING'} expected API36/google_apis/x86_64"
        )

    if failures:
        raise AvdPreparationError("; ".join(failures))
    return observed


def prepare_avd(avd_dir: Path, evidence_dir: Path) -> dict[str, object]:
    avd_dir = Path(avd_dir)
    evidence_dir = Path(evidence_dir)
    config_path = avd_dir / "config.ini"
    hardware_path = avd_dir / "hardware-qemu.ini"
    if not config_path.is_file():
        raise AvdPreparationError(f"AVD config missing: {config_path}")

    config = _read_ini(config_path)
    observed = _validate_config(config)
    evidence_dir.mkdir(parents=True, exist_ok=True)

    hardware_snapshot = evidence_dir / "avd-hardware-qemu-before-launch.ini"
    hardware_present = hardware_path.exists()
    hardware_sha256 = None
    if hardware_present:
        if hardware_path.is_symlink() or not hardware_path.is_file():
            raise AvdPreparationError(
                f"generated QEMU profile is not a regular file: {hardware_path}"
            )
        if hardware_snapshot.exists():
            raise AvdPreparationError(
                f"refusing to overwrite prior pre-launch evidence: {hardware_snapshot}"
            )
        hardware_sha256 = _sha256(hardware_path)
        hardware_snapshot.write_bytes(hardware_path.read_bytes())
        hardware_path.unlink()

    if hardware_path.exists():
        raise AvdPreparationError("stale hardware-qemu.ini remains before emulator launch")

    report: dict[str, object] = {
        "status": "PRELAUNCH_AVD_CONFIG_VALIDATED",
        "timestamp_utc": datetime.now(timezone.utc).isoformat(),
        "avd_dir": str(avd_dir),
        "config_sha256": _sha256(config_path),
        "config_values": observed,
        "stale_hardware_qemu_ini_found": hardware_present,
        "stale_hardware_qemu_ini_sha256": hardware_sha256,
        "stale_hardware_qemu_ini_evidence": (
            hardware_snapshot.name if hardware_present else None
        ),
        "stale_hardware_qemu_ini_removed": hardware_present,
        "effective_heap_post_boot_gate": "STRICT_512_MIB_REQUIRED",
    }
    report_path = evidence_dir / "avd-prelaunch-report.json"
    report_path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    return report


def main() -> int:
    avd_home = os.environ.get("ANDROID_AVD_HOME", "").strip()
    avd_name = os.environ.get("YUJIAN_API36_AVD_NAME", "test").strip()
    try:
        if not avd_home:
            raise AvdPreparationError("ANDROID_AVD_HOME is unset")
        report = prepare_avd(Path(avd_home) / f"{avd_name}.avd", EVIDENCE_DIR)
        print("API36_AVD_PRELAUNCH_PASS")
        print(json.dumps(report, ensure_ascii=False, sort_keys=True))
        return 0
    except (AvdPreparationError, OSError) as error:
        EVIDENCE_DIR.mkdir(parents=True, exist_ok=True)
        failure = {
            "status": "API36_AVD_PRELAUNCH_FAIL",
            "timestamp_utc": datetime.now(timezone.utc).isoformat(),
            "error": f"{type(error).__name__}: {error}",
        }
        (EVIDENCE_DIR / "avd-prelaunch-report.json").write_text(
            json.dumps(failure, indent=2) + "\n", encoding="utf-8"
        )
        print(f"API36_AVD_PRELAUNCH_FAIL={failure['error']}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
