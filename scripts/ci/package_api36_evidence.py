#!/usr/bin/env python3
"""Refresh evidence checksums and create a verified API 36 evidence archive."""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import pathlib
import shutil
import tempfile
import zipfile


def _sha256(path: pathlib.Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def _copy_or_mark(root: pathlib.Path, destination: str, candidates: tuple[pathlib.Path, ...]) -> None:
    target = root / destination
    target.parent.mkdir(parents=True, exist_ok=True)
    source = next((path for path in candidates if path.is_file()), None)
    if source is not None:
        if source.resolve() != target.resolve():
            shutil.copyfile(source, target)
    else:
        if target.suffix == ".json":
            content = json.dumps({"status": "NOT_CAPTURED", "candidate_sources": [str(path) for path in candidates]}, indent=2) + "\n"
        elif target.suffix == ".xml":
            content = '<?xml version="1.0" encoding="UTF-8"?><not-captured status="NOT_CAPTURED"/>\n'
        elif target.suffix == ".csv":
            content = "status\nNOT_CAPTURED\n"
        else:
            content = "NOT_CAPTURED: " + ", ".join(str(path) for path in candidates) + "\n"
        target.write_text(content, encoding="utf-8")


def _materialize_v33_layout(
    root: pathlib.Path,
    source_sha: str | None,
    source_diff: pathlib.Path | None,
    apk_dir: pathlib.Path | None,
    model_contract: pathlib.Path | None,
) -> None:
    result_path = root / "runtime-result.json"
    try:
        result = json.loads(result_path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        result = {}
    if source_sha is None:
        source_sha = result.get("source_sha") if isinstance(result, dict) else None
    (root / "source_head.txt").write_text(f"{source_sha or 'NOT_RECORDED'}\n", encoding="utf-8")
    if source_diff is not None and source_diff.is_file():
        shutil.copyfile(source_diff, root / "source_diff.patch")
    else:
        (root / "source_diff.patch").write_text("NOT_CAPTURED: exact-head source diff unavailable\n", encoding="utf-8")

    slim = root / "business-events" / "YuJian_SlimSAM_Preload_Evidence"
    business = root / "business-events" / "rr09-gold-transfer-production"
    cases = root / "test-cases"
    runtime_candidates = (slim / "model_runtime_state.json",)
    timing_candidates = (slim / "slimsam_timing.json",)
    perf_candidates = (slim / "performance" / "baseline" / "api36_baseline.json",)
    cancellation_candidates = timing_candidates
    mappings = {
        "runtime/runtime_initialization_timeline.json": timing_candidates,
        "runtime/runtime_ready_report.json": runtime_candidates,
        "runtime/model_runtime_state.json": runtime_candidates,
        "native/native_session_state_trace.json": runtime_candidates,
        "native/native_run_lease_trace.json": (slim / "slimsam_execution_trace.csv",),
        "native/termination_trace.json": cancellation_candidates,
        "native/poison_state_trace.json": cancellation_candidates,
        "native/recovery_report.json": cancellation_candidates,
        "performance/encoder_real_photo_metrics.json": perf_candidates,
        "performance/encoder_median_p95.json": perf_candidates,
        "performance/decoder_metrics.json": perf_candidates,
        "performance/memory_profile.json": (slim / "memory_profile.json",),
        "performance/native_memory_redline.json": (slim / "native_memory_redline.json",),
        "photos/five_photo_manifest.json": timing_candidates,
        "photos/five_photo_results.json": timing_candidates,
        "photos/four_photo_regression.json": (slim / "four_photo_regression.json",),
        "result/stage05_snapshot.json": (business / "stage05_snapshot.json", business / "Stage05_Snapshot.json"),
        "result/stage10_13_5_timeline.json": (business / "Stage_Timeline.json",),
        "result/return_render_receipt.json": (business / "Return_Event.json",),
        "result/glyph_draw_receipt.json": (business / "Result_Handoff_Trace.json",),
        "result/result_handoff_trace.json": (business / "Result_Handoff_Trace.json",),
        "result/result_geometry.json": (business / "Result_Geometry.json",),
        "result/result_stable_receipt.json": (business / "Result_Handoff_Trace.json",),
        "instrumentation/instrumentation.log": (root / "instrumentation.log",),
        "instrumentation/instrumentation_results.xml": (root / "instrumentation_results.xml",),
        "instrumentation/thread_dump.txt": tuple(root.glob("test-cases/*/watchdog/*/thread_dump_requests.txt")),
        "memory/host_memory.json": (root / "host-memory-preflight.json",),
        "memory/emulator_memory.json": (root / "emulator-memory-snapshots.txt",),
        "memory/rss_pss_native_heap.json": (slim / "memory_profile.json",),
        "memory/swap.json": (root / "memory-analysis.json",),
        "memory/lowmemorykiller.json": (root / "lowmemorykiller-events.txt",),
        "ci/kvm_preflight.txt": (root / "kvm-preflight.txt",),
        "ci/emulator_boot.txt": (root / "device-readiness.txt",),
        "ci/adb_devices.txt": (root / "adb-devices-ready.txt",),
        "ci/api36_full_acceptance.json": (result_path,),
        "ci/junit_results.xml": (root / "instrumentation_results.xml",),
    }
    for destination, candidates in mappings.items():
        _copy_or_mark(root, destination, candidates)

    screenshot_dir = root / "instrumentation" / "screenshots"
    video_dir = root / "instrumentation" / "videos"
    photo_subdirs = (
        "photos/photo_identity", "photos/detector", "photos/classifier", "photos/encoder",
        "photos/decoder", "photos/masks", "photos/contours", "photos/fish_paths",
    )
    for directory in (screenshot_dir, video_dir, *(root / item for item in photo_subdirs)):
        directory.mkdir(parents=True, exist_ok=True)
        if not any(directory.iterdir()):
            (directory / "NOT_CAPTURED.txt").write_text("No artifacts were captured for this category.\n", encoding="utf-8")
    for source in (root / "screenshots").glob("*"):
        if source.is_file():
            shutil.copyfile(source, screenshot_dir / source.name)
    video = root / "recognition-result-api36.mp4"
    if video.is_file():
        shutil.copyfile(video, video_dir / video.name)

    apk_target = root / "apk"
    apk_target.mkdir(parents=True, exist_ok=True)
    apk_copied = False
    if apk_dir is not None:
        apk = apk_dir / "app-debug.apk"
        if apk.is_file():
            shutil.copyfile(apk, apk_target / "YuJian_Debug.apk")
            (apk_target / "apk_sha256.txt").write_text(f"{_sha256(apk)}  YuJian_Debug.apk\n", encoding="utf-8")
            apk_copied = True
        test_apk = apk_dir / "app-debug-androidTest.apk"
        if test_apk.is_file():
            shutil.copyfile(test_apk, apk_target / "app-debug-androidTest.apk")
    if not apk_copied:
        (apk_target / "YuJian_Debug.apk").write_text("NOT_CAPTURED: exact-head Debug APK unavailable\n", encoding="utf-8")
        (apk_target / "apk_sha256.txt").write_text("NOT_CAPTURED: APK SHA256 unavailable\n", encoding="utf-8")
    if model_contract is not None and model_contract.is_file():
        shutil.copyfile(model_contract, apk_target / "model_release_contract.json")
        (apk_target / "model_sha256.txt").write_text(
            json.dumps(json.loads(model_contract.read_text(encoding="utf-8")), indent=2) + "\n", encoding="utf-8"
        )
    else:
        (apk_target / "model_sha256.txt").write_text("NOT_CAPTURED: model release contract unavailable\n", encoding="utf-8")
    if apk_dir is not None and (apk_dir / "signature_report.txt").is_file():
        shutil.copyfile(apk_dir / "signature_report.txt", apk_target / "signature_report.txt")
    _copy_or_mark(root, "apk/signature_report.txt", (apk_target / "signature_report.txt",))

    reports = root / "reports"
    reports.mkdir(parents=True, exist_ok=True)
    failure = result.get("failure_reason", "NOT_RECORDED") if isinstance(result, dict) else "NOT_RECORDED"
    classification = result.get("classification", "NOT_RECORDED") if isinstance(result, dict) else "NOT_RECORDED"
    (reports / "root_cause_report.md").write_text(
        f"# Runtime root cause report\n\n- Source: `{source_sha or 'NOT_RECORDED'}`\n- Classification: `{classification}`\n- Observed failure: `{failure}`\n\nSee structured case logs and runtime traces for source evidence.\n",
        encoding="utf-8",
    )
    (reports / "fix_summary.md").write_text(
        "# Fix summary\n\nStartup no longer waits for a full synthetic Encoder inference before publishing Runtime READY. "
        "The acceptance verdict remains evidence-derived; this report does not claim full runtime success by itself.\n",
        encoding="utf-8",
    )
    perf_path = root / "performance" / "encoder_real_photo_metrics.json"
    try:
        perf = json.loads(perf_path.read_text(encoding="utf-8"))
        stats = perf.get("performance_statistics", {})
        encoder = stats.get("real_photo_encoder_native_ms", {})
        after = f"median={encoder.get('median_ms', 'NOT_CAPTURED')}ms, p95={encoder.get('p95_ms', 'NOT_CAPTURED')}ms"
    except (OSError, ValueError, AttributeError):
        after = "NOT_CAPTURED"
    (reports / "performance_comparison.md").write_text(
        "# Performance comparison\n\n"
        "Historical Run #4253 measured approximately 57.1 seconds for a **synthetic** Encoder warm-up; it was not a real-photo Encoder baseline.\n\n"
        f"Current real-photo Encoder statistics: {after}. No numeric before/after performance improvement is claimed without comparable real-photo samples.\n",
        encoding="utf-8",
    )
    (reports / "final_acceptance_report.md").write_text(
        f"# Final acceptance report\n\n- Source: `{source_sha or 'NOT_RECORDED'}`\n- Status: `{classification}`\n- Failure: `{failure}`\n",
        encoding="utf-8",
    )

    file_rows = sorted(
        path.relative_to(root).as_posix() for path in root.rglob("*")
        if path.is_file() and path.name not in {"manifest.json", "SHA256SUMS", "evidence-sha256sums.txt"}
    )
    manifest = {
        "source_sha": source_sha,
        "acceptance_mode": "API36_FULL_ACCEPTANCE",
        "classification": classification,
        "failure_reason": failure,
        "file_count_excluding_manifests": len(file_rows),
        "files": file_rows,
    }
    (root / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")


def package_evidence(
    root: pathlib.Path,
    output: pathlib.Path,
    *,
    v33: bool = False,
    source_sha: str | None = None,
    source_diff: pathlib.Path | None = None,
    apk_dir: pathlib.Path | None = None,
    model_contract: pathlib.Path | None = None,
) -> tuple[int, str]:
    root = root.resolve()
    output = output.resolve()
    root.mkdir(parents=True, exist_ok=True)
    output.parent.mkdir(parents=True, exist_ok=True)
    if output == root or root in output.parents:
        raise ValueError("evidence archive must be outside its source directory")

    if v33:
        _materialize_v33_layout(root, source_sha, source_diff, apk_dir, model_contract)

    sums_path = root / "evidence-sha256sums.txt"
    evidence_files = sorted(
        path for path in root.rglob("*")
        if path.is_file() and path.name not in {sums_path.name, "SHA256SUMS"}
    )
    rows = [f"{_sha256(path)}  {path.relative_to(root).as_posix()}\n" for path in evidence_files]
    with tempfile.NamedTemporaryFile(
        mode="w", encoding="utf-8", dir=root.parent, prefix="evidence-sha256sums-", suffix=".tmp", delete=False
    ) as temporary:
        temporary.write("".join(rows))
        temporary_path = pathlib.Path(temporary.name)
    os.replace(temporary_path, sums_path)
    if v33:
        sha_sums = root / "SHA256SUMS"
        sha_sums.write_text(sums_path.read_text(encoding="utf-8"), encoding="utf-8")

    for line in sums_path.read_text(encoding="utf-8").splitlines():
        digest, relative = line.split("  ", 1)
        relative_path = pathlib.PurePosixPath(relative)
        if relative_path.is_absolute() or ".." in relative_path.parts:
            raise ValueError(f"unsafe evidence checksum path: {relative}")
        path = root.joinpath(*relative_path.parts)
        if not path.is_file() or _sha256(path) != digest:
            raise ValueError(f"evidence checksum mismatch: {relative}")

    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        for path in sorted(root.rglob("*")):
            if path.is_file():
                archive.write(path, path.relative_to(root).as_posix())
    with zipfile.ZipFile(output) as archive:
        if archive.testzip() is not None:
            raise ValueError("evidence ZIP integrity check failed")
        members = set(archive.namelist())
        if "evidence-sha256sums.txt" not in members:
            raise ValueError("evidence ZIP is missing evidence-sha256sums.txt")

    digest = _sha256(output)
    sidecar = output.with_suffix(output.suffix + ".sha256")
    sidecar.write_text(f"{digest}  {output.name}\n", encoding="utf-8")
    if _sha256(output) != digest or sidecar.read_text(encoding="utf-8") != f"{digest}  {output.name}\n":
        raise ValueError("evidence ZIP SHA256 sidecar verification failed")
    return output.stat().st_size, digest


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", required=True, type=pathlib.Path)
    parser.add_argument("--output", required=True, type=pathlib.Path)
    parser.add_argument("--v33", action="store_true", help="materialize the V3.3 evidence schema")
    parser.add_argument("--source-sha")
    parser.add_argument("--source-diff", type=pathlib.Path)
    parser.add_argument("--apk-dir", type=pathlib.Path)
    parser.add_argument("--model-contract", type=pathlib.Path)
    args = parser.parse_args()
    size, digest = package_evidence(
        args.root,
        args.output,
        v33=args.v33,
        source_sha=args.source_sha,
        source_diff=args.source_diff,
        apk_dir=args.apk_dir,
        model_contract=args.model_contract,
    )
    print(f"API36_EVIDENCE_ZIP={args.output} bytes={size} sha256={digest}")
    print(f"API36_EVIDENCE_SHA256_SIDECAR={args.output}.sha256")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
