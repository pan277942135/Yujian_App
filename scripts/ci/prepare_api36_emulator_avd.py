#!/usr/bin/env python3
"""Prepare and record the frozen API 36 AVD request before emulator launch.

The Emulator Runner creates a fresh AVD. This hook only verifies its source
image, CPU/RAM settings and the requested ``vm.heapSize``. It never edits or
deletes ``hardware-qemu.ini``; effective values are observed after boot by the
independent resource gate.
"""

from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys
from datetime import datetime, timezone


EVIDENCE_DIR = Path("evidence/runtime/recognition-result-api36")
EXPECTED_CONFIG = {
    "hw.cpu.ncore": "4",
    "hw.ramSize": "4096",
    "vm.heapSize": "512",
}
AOSP_DEFAULT_VM_HEAP_MB = 228
FORBIDDEN_CONFIG = "hw.heapSize"
EXPECTED_EMULATOR_VERSION = "37.3.10.0"
EXPECTED_EMULATOR_BUILD_ID = "16970787"
EXPECTED_IMAGE_SUFFIX = "system-images/android-36/google_apis/x86_64"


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


def _os_release() -> dict[str, str]:
    try:
        return platform.freedesktop_os_release()
    except (AttributeError, OSError):
        values: dict[str, str] = {}
        path = Path("/etc/os-release")
        if path.is_file():
            for line in path.read_text(encoding="utf-8").splitlines():
                key, sep, value = line.partition("=")
                if sep:
                    values[key] = value.strip().strip('"')
        return values


def _validate_emulator_version(output: str) -> dict[str, str]:
    version = re.search(r"Android emulator version\s+([0-9.]+)", output)
    build_id = re.search(r"build_id\s+(\d+)", output)
    if version is None or build_id is None:
        raise AvdPreparationError("could not parse emulator version and build_id")
    actual = {"version": version.group(1), "build_id": build_id.group(1)}
    if actual["version"] != EXPECTED_EMULATOR_VERSION:
        raise AvdPreparationError(
            f"emulator version={actual['version']} expected={EXPECTED_EMULATOR_VERSION}"
        )
    if actual["build_id"] != EXPECTED_EMULATOR_BUILD_ID:
        raise AvdPreparationError(
            f"emulator build_id={actual['build_id']} expected={EXPECTED_EMULATOR_BUILD_ID}"
        )
    return actual


def _emulator_binary_path() -> Path:
    # android-emulator-runner launches $ANDROID_HOME/emulator/emulator. Probe
    # that exact binary first so a stale ANDROID_SDK_ROOT cannot validate a
    # different Emulator build than the one that will actually start.
    android_home = os.environ.get("ANDROID_HOME", "").strip()
    if android_home:
        binary = Path(android_home) / "emulator" / "emulator"
        if not binary.is_file() or not os.access(binary, os.X_OK):
            raise AvdPreparationError(
                f"Emulator Runner binary missing or not executable: {binary}"
            )
        return binary

    sdk_root = os.environ.get("ANDROID_SDK_ROOT", "").strip()
    if sdk_root:
        binary = Path(sdk_root) / "emulator" / "emulator"
        if binary.is_file() and os.access(binary, os.X_OK):
            return binary
    located = shutil.which("emulator")
    if located:
        binary = Path(located)
        if binary.is_file() and os.access(binary, os.X_OK):
            return binary
    raise AvdPreparationError("Android Emulator binary not found")


def _emulator_version_output(binary: Path | None = None) -> str:
    binary = binary or _emulator_binary_path()
    result = subprocess.run(
        [str(binary), "-version"], check=True, capture_output=True,
        text=True, timeout=20,
    )
    return result.stdout + result.stderr


def _validate_and_update_config(config_path: Path) -> dict[str, list[str]]:
    lines = config_path.read_text(encoding="utf-8").splitlines()
    values = _read_ini(config_path)
    if values.get(FORBIDDEN_CONFIG):
        raise AvdPreparationError(
            f"unsupported config {FORBIDDEN_CONFIG} is present: {values[FORBIDDEN_CONFIG]}"
        )

    for key, expected in EXPECTED_CONFIG.items():
        found = values.get(key, [])
        if len(found) > 1:
            raise AvdPreparationError(f"duplicate config {key}: {found}")
        if found:
            try:
                found_mb = _mb(found[0])
            except AvdPreparationError:
                found_mb = None
            if found_mb != int(expected):
                if key == "vm.heapSize" and found_mb == AOSP_DEFAULT_VM_HEAP_MB:
                    for index, line in enumerate(lines):
                        config_key, separator, _ = line.partition("=")
                        if separator and config_key.strip() == key:
                            lines[index] = f"{key}={expected}"
                            break
                    continue
                raise AvdPreparationError(
                    f"conflicting config {key}={found[0]} expected={expected}"
                )
        else:
            lines.append(f"{key}={expected}")

    for key, expected in {
        "hw.cpu.arch": "x86_64",
    }.items():
        found = values.get(key, [])
        if len(found) != 1 or found[0].lower() != expected:
            raise AvdPreparationError(
                f"config {key}={found or 'MISSING'} expected exactly one {expected}"
            )

    image_values = values.get("image.sysdir.1", [])
    if len(image_values) != 1 or not image_values[0].replace("\\", "/").rstrip("/").endswith(EXPECTED_IMAGE_SUFFIX):
        raise AvdPreparationError(
            f"config image.sysdir.1={image_values or 'MISSING'} expected API36/google_apis/x86_64"
        )

    updated = "\n".join(lines) + "\n"
    original = config_path.read_text(encoding="utf-8")
    if updated != original:
        config_path.write_text(updated, encoding="utf-8")
    final = _read_ini(config_path)
    if final.get(FORBIDDEN_CONFIG):
        raise AvdPreparationError(f"unsupported config {FORBIDDEN_CONFIG} is present")
    for key, expected in EXPECTED_CONFIG.items():
        if len(final.get(key, [])) != 1:
            raise AvdPreparationError(f"config {key} is not unique after preparation")
        if _mb(final[key][0]) != int(expected):
            raise AvdPreparationError(f"config {key} changed during preparation")
    return final


def prepare_avd(
    avd_dir: Path,
    evidence_dir: Path,
    *,
    source_sha: str | None = None,
    emulator_version_output: str | None = None,
    emulator_binary_path: str | None = None,
    os_release: dict[str, str] | None = None,
) -> dict[str, object]:
    avd_dir = Path(avd_dir)
    evidence_dir = Path(evidence_dir)
    source_sha = source_sha or os.environ.get("SOURCE_SHA") or os.environ.get("GITHUB_SHA")
    config_path = avd_dir / "config.ini"
    hardware_path = avd_dir / "hardware-qemu.ini"
    if not source_sha or not re.fullmatch(r"[0-9a-f]{40}", source_sha):
        raise AvdPreparationError("SOURCE_SHA must be a full 40-character commit SHA")
    if not config_path.is_file():
        raise AvdPreparationError(f"AVD config missing: {config_path}")

    evidence_dir.mkdir(parents=True, exist_ok=True)
    generated_config_snapshot = evidence_dir / "avd-config-generated.txt"
    generated_config_snapshot.write_bytes(config_path.read_bytes())
    generated_config_values = _read_ini(config_path)
    generated_heap_values = generated_config_values.get("vm.heapSize", [])
    if not generated_heap_values:
        vm_heap_request_action = "ADDED_REQUEST"
        vm_heap_request_prior_value: str | None = None
    elif len(generated_heap_values) == 1 and _mb(generated_heap_values[0]) == 512:
        vm_heap_request_action = "RETAINED_512_REQUEST"
        vm_heap_request_prior_value = generated_heap_values[0]
    elif len(generated_heap_values) == 1 and _mb(generated_heap_values[0]) == AOSP_DEFAULT_VM_HEAP_MB:
        vm_heap_request_action = "REPLACED_AOSP_DEFAULT_228_WITH_512"
        vm_heap_request_prior_value = generated_heap_values[0]
    else:
        vm_heap_request_action = "CONFLICTING_REQUEST"
        vm_heap_request_prior_value = ",".join(generated_heap_values)

    # A forced fresh AVD must not arrive with a generated post-launch profile.
    # Preserve the bytes and fail closed; never delete it to manufacture a pass.
    if hardware_path.exists():
        if hardware_path.is_symlink() or not hardware_path.is_file():
            raise AvdPreparationError(
                f"unexpected non-regular hardware-qemu.ini before launch: {hardware_path}"
            )
        raise AvdPreparationError(
            "hardware-qemu.ini already exists before fresh AVD launch; preserved in place"
        )

    config_values = _validate_and_update_config(config_path)
    emulator_binary = (
        Path(emulator_binary_path)
        if emulator_binary_path is not None
        else (_emulator_binary_path() if emulator_version_output is None else None)
    )
    version_text = (
        emulator_version_output
        if emulator_version_output is not None
        else _emulator_version_output(emulator_binary)
    )
    emulator = _validate_emulator_version(version_text)
    os_info = os_release if os_release is not None else _os_release()
    runner = f"ubuntu-{os_info.get('VERSION_ID', 'unknown')}" if os_info.get("ID") == "ubuntu" else "unknown"
    if runner != "ubuntu-24.04":
        raise AvdPreparationError(f"runner={runner} expected ubuntu-24.04")

    evidence_dir.mkdir(parents=True, exist_ok=True)
    config_snapshot = evidence_dir / "avd-config-before-launch.txt"
    config_snapshot.write_bytes(config_path.read_bytes())
    version_path = evidence_dir / "emulator-version.txt"
    version_path.write_text(version_text.rstrip() + "\n", encoding="utf-8")

    normalized_values: dict[str, object] = {}
    for key, values in config_values.items():
        if key in EXPECTED_CONFIG:
            normalized_values[key] = _mb(values[0])
        elif key in {"hw.cpu.arch", "image.sysdir.1"}:
            normalized_values[key] = values[0]
    report: dict[str, object] = {
        "contract_version": "API36_RESOURCE_CONTRACT_V3_4",
        "source_sha": source_sha,
        "timestamp_utc": datetime.now(timezone.utc).isoformat(),
        "test_stage": "AVD_PRELAUNCH",
        "status": "PRELAUNCH_CONFIG_PASS",
        "runner": runner,
        "emulator_version": emulator["version"],
        "emulator_build_id": emulator["build_id"],
        "emulator_binary": str(emulator_binary) if emulator_binary else "INJECTED_TEST_VALUE",
        "api_level": 36,
        "abi": "x86_64",
        "cpu_cores": 4,
        "requested_ram_mb": 4096,
        "requested_vm_heap_mb": 512,
        "generated_config_sha256": _sha256(generated_config_snapshot),
        "vm_heap_request_action": vm_heap_request_action,
        "vm_heap_request_prior_value": vm_heap_request_prior_value,
        "unsupported_hw_heap_size_present": False,
        "avd_dir": str(avd_dir),
        "config_sha256": _sha256(config_path),
        "config_snapshot": config_snapshot.name,
        "emulator_version_log": version_path.name,
        "config_values": normalized_values,
        "hardware_qemu_ini_exists_before_launch": False,
        "effective_vm_heap_mb": None,
        "resource_gate": "NOT_YET_RUN",
    }
    report_path = evidence_dir / "avd-prelaunch-report.json"
    report_path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    return report


def main() -> int:
    avd_home = os.environ.get("ANDROID_AVD_HOME", "").strip()
    avd_name = os.environ.get("YUJIAN_API36_AVD_NAME", "test").strip()
    source_sha = os.environ.get("SOURCE_SHA") or os.environ.get("GITHUB_SHA")
    try:
        if not avd_home:
            raise AvdPreparationError("ANDROID_AVD_HOME is unset")
        report = prepare_avd(
            Path(avd_home) / f"{avd_name}.avd",
            EVIDENCE_DIR,
            source_sha=source_sha,
        )
        print("API36_AVD_PRELAUNCH_PASS")
        print(json.dumps(report, ensure_ascii=False, sort_keys=True))
        return 0
    except (AvdPreparationError, OSError, subprocess.SubprocessError) as error:
        EVIDENCE_DIR.mkdir(parents=True, exist_ok=True)
        failure = {
            "contract_version": "API36_RESOURCE_CONTRACT_V3_4",
            "source_sha": source_sha,
            "timestamp_utc": datetime.now(timezone.utc).isoformat(),
            "test_stage": "AVD_PRELAUNCH",
            "status": "API36_AVD_PRELAUNCH_FAIL",
            "resource_gate": "INFRA_BLOCKED",
            "failure_reason": f"{type(error).__name__}: {error}",
        }
        (EVIDENCE_DIR / "avd-prelaunch-report.json").write_text(
            json.dumps(failure, indent=2) + "\n", encoding="utf-8"
        )
        print(f"API36_AVD_PRELAUNCH_FAIL={failure['failure_reason']}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
