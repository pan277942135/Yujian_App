#!/usr/bin/env python3
"""Fetch one same-run APK pair and dispatch the fixed API 36 recognition Job."""

from __future__ import annotations

import argparse
import hashlib
import http.client
import json
import os
import re
import ssl
import sys
import tempfile
import time
import urllib.error
import urllib.request
import uuid
import zipfile
from pathlib import Path, PurePosixPath
from typing import Any
from urllib.parse import urlsplit


DEFAULT_REPOSITORY = "pan277942135/Yujian_App"
DEFAULT_SOURCE_SHA = "3f45dac423947120a12709df9d41a11f01f456fe"
DEFAULT_CI_RUN_ID = "47026650336"
DEFAULT_ARTIFACT_ID = "15682369566"
DEFAULT_RUNNER_URL = "https://ai-orb-qa-runner.taild037a8.ts.net:8443"
FIXED_TEST_CLASS = "com.yujian.ai.RecognitionResultHandoffProductionNavigationTest"
FIXED_TEST_METHOD = "hostedApi36HomePickerAutoRecognitionCompletesResultHandoff"
FROZEN_STAGE_IDS = (
    "PHOTO_STABLE", "ORB_WAKE", "ORB_RELEASE", "PERIMETER_ARRIVAL", "PATH_TO_FISH",
    "CONTOUR_A", "CONTOUR_B", "CONTOUR_C", "FISH_GOLD_PEAK", "ORB_RETURN",
    "ORB_TO_NAME", "SPECIES_NAME_REVEAL", "RESIDUE_SETTLE",
)
FROZEN_HANDOFF_STAGES = (
    "NAME_STABLE", "PHOTO_SETTLE", "RESULT_SCENE_HANDOFF", "RESULT_INFO_ARRIVAL", "RESULT_SCENE_STABLE",
)
BASELINE_APP_SHA256 = "125e86f388484993e0ddd18ddd9d6c95f2efa6e7ef2984043b6a1b709b50e0ce"
BASELINE_APP_BYTES = 200151991
MAX_ARTIFACT_BYTES = 2 * 1024 * 1024 * 1024
MAX_APK_BYTES = 1024 * 1024 * 1024
HEX_SHA256 = re.compile(r"^[0-9a-f]{64}$")
HEX_SOURCE_SHA = re.compile(r"^[0-9a-f]{40}$")


class WorkBlocked(RuntimeError):
    def __init__(self, point: str, condition: str):
        super().__init__(condition)
        self.point = point
        self.condition = condition


def sha256_file(path: Path) -> tuple[str, int]:
    digest = hashlib.sha256()
    size = 0
    with path.open("rb") as source:
        while True:
            block = source.read(1024 * 1024)
            if not block:
                break
            digest.update(block)
            size += len(block)
    return digest.hexdigest(), size


def reassemble_chunk_manifest(
    manifest_path: Path,
    destination: Path,
    source_sha: str,
    ci_run_id: str,
    artifact_id: str,
) -> dict[str, Any]:
    """Reassemble Library-exported chunks only after per-chunk and archive checks."""
    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise WorkBlocked("artifact_chunk_manifest", f"Chunk manifest could not be read: {type(exc).__name__}") from None
    if not isinstance(manifest, dict) or manifest.get("schema_version") != 1:
        raise WorkBlocked("artifact_chunk_manifest", "Chunk manifest schema_version must be 1")
    identity = manifest.get("artifact")
    if not isinstance(identity, dict):
        raise WorkBlocked("artifact_chunk_manifest", "Chunk manifest has no artifact identity object")
    expected_identity = {
        "repository": DEFAULT_REPOSITORY,
        "source_sha": source_sha,
        "ci_run_id": ci_run_id,
        "artifact_id": artifact_id,
    }
    if any(identity.get(key) != value for key, value in expected_identity.items()):
        raise WorkBlocked("artifact_chunk_identity", "Chunk manifest repository, source SHA, run ID, or artifact ID does not match the locked V1.4 candidate")
    archive_sha = identity.get("archive_sha256")
    archive_bytes = identity.get("archive_size_bytes")
    chunks = manifest.get("chunks")
    if not HEX_SHA256.fullmatch(str(archive_sha or "")) or type(archive_bytes) is not int or not 0 < archive_bytes <= MAX_ARTIFACT_BYTES:
        raise WorkBlocked("artifact_chunk_manifest", "Chunk manifest archive hash or size is invalid")
    if not isinstance(chunks, list) or not chunks or len(chunks) > 100_000:
        raise WorkBlocked("artifact_chunk_manifest", "Chunk manifest must contain 1 to 100000 ordered chunk entries")

    base = manifest_path.resolve().parent
    if any(not isinstance(row, dict) or type(row.get("index")) is not int for row in chunks):
        raise WorkBlocked("artifact_chunk_manifest", "Every chunk entry must have an integer index")
    ordered = sorted(chunks, key=lambda item: item["index"])
    if [row["index"] for row in ordered] != list(range(len(chunks))):
        raise WorkBlocked("artifact_chunk_manifest", "Chunk indexes must be unique, contiguous, and start at zero")
    total_declared = 0
    destination.parent.mkdir(parents=True, exist_ok=True)
    whole_digest = hashlib.sha256()
    written = 0
    try:
        with destination.open("wb") as output:
            for row in ordered:
                if not isinstance(row, dict):
                    raise WorkBlocked("artifact_chunk_manifest", "Chunk entry must be a JSON object")
                relative_text = row.get("path")
                size_expected = row.get("size_bytes")
                sha_expected = row.get("sha256")
                if not isinstance(relative_text, str) or "\\" in relative_text:
                    raise WorkBlocked("artifact_chunk_manifest", "Chunk path must be a relative POSIX path")
                relative = PurePosixPath(relative_text)
                if relative.is_absolute() or ".." in relative.parts or not relative.parts:
                    raise WorkBlocked("artifact_chunk_manifest", "Chunk path escapes the manifest directory")
                chunk_path = base.joinpath(*relative.parts)
                if chunk_path.is_symlink() or not chunk_path.is_file() or not chunk_path.resolve().is_relative_to(base):
                    raise WorkBlocked("artifact_chunk_missing", f"Chunk {row.get('index')} is missing or outside the manifest directory")
                if type(size_expected) is not int or size_expected <= 0 or not HEX_SHA256.fullmatch(str(sha_expected or "")):
                    raise WorkBlocked("artifact_chunk_manifest", f"Chunk {row.get('index')} has an invalid size or SHA-256")
                total_declared += size_expected
                if total_declared > MAX_ARTIFACT_BYTES:
                    raise WorkBlocked("artifact_size", "Chunked artifact exceeds the 2 GiB client limit")
                chunk_digest = hashlib.sha256()
                chunk_bytes = 0
                with chunk_path.open("rb") as source:
                    while True:
                        block = source.read(1024 * 1024)
                        if not block:
                            break
                        chunk_digest.update(block)
                        whole_digest.update(block)
                        chunk_bytes += len(block)
                        written += len(block)
                        output.write(block)
                if chunk_bytes != size_expected or chunk_digest.hexdigest() != sha_expected:
                    raise WorkBlocked("artifact_chunk_integrity", f"Chunk {row['index']} failed its size or SHA-256 check")
        if total_declared != archive_bytes or written != archive_bytes or whole_digest.hexdigest() != archive_sha:
            raise WorkBlocked("artifact_integrity", "Reassembled archive failed its declared size or SHA-256 check")
    except OSError as exc:
        raise WorkBlocked("artifact_chunk_read", f"Chunk materialization failed: {type(exc).__name__}") from None
    return {"archive_sha256": archive_sha, "archive_bytes": archive_bytes, "chunk_count": len(chunks)}


def validate_artifact_metadata(
    payload: dict[str, Any], source_sha: str, ci_run_id: str, artifact_id: str,
) -> dict[str, Any]:
    """Bind a local ZIP or chunk set to GitHub's artifact/run metadata."""
    workflow_run = payload.get("workflow_run")
    digest = payload.get("digest")
    size = payload.get("size_in_bytes")
    expected_name_prefix = f"YuJian-runtime-apks-{source_sha}-"
    if (
        str(payload.get("id")) != str(artifact_id)
        or not isinstance(workflow_run, dict)
        or str(workflow_run.get("id")) != str(ci_run_id)
        or workflow_run.get("head_sha") != source_sha
        or not str(payload.get("name", "")).startswith(expected_name_prefix)
        or payload.get("expired") is not False
        or type(size) is not int
        or not 0 < size <= MAX_ARTIFACT_BYTES
    ):
        raise WorkBlocked("artifact_metadata_identity", "GitHub artifact metadata does not match the locked run, source SHA, ID, and expected V1.4 artifact name")
    match = re.fullmatch(r"sha256:([0-9a-f]{64})", str(digest or ""))
    if not match:
        raise WorkBlocked("artifact_metadata_digest", "GitHub artifact metadata has no valid SHA-256 digest")
    return {"name": payload["name"], "archive_sha256": match.group(1), "archive_bytes": size}


def fetch_artifact_metadata(source_sha: str, ci_run_id: str, artifact_id: str, token: str) -> dict[str, Any]:
    api_url = f"https://api.github.com/repos/{DEFAULT_REPOSITORY}/actions/artifacts/{artifact_id}"

    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, request, response, code, message, headers, new_url):
            return None

    request = urllib.request.Request(
        api_url,
        headers={"Accept": "application/vnd.github+json", "Authorization": f"Bearer {token}", "X-GitHub-Api-Version": "2022-11-28"},
    )
    try:
        with urllib.request.build_opener(NoRedirect).open(request, timeout=30) as response:
            if response.status != 200:
                raise WorkBlocked("artifact_metadata", f"GitHub artifact metadata returned HTTP {response.status}")
            payload = json.loads(response.read(128 * 1024))
    except urllib.error.HTTPError as exc:
        raise WorkBlocked("artifact_metadata", f"GitHub artifact metadata returned HTTP {exc.code}") from None
    except urllib.error.URLError as exc:
        raise WorkBlocked("artifact_metadata", f"GitHub artifact metadata request failed: {type(exc.reason).__name__}") from None
    except json.JSONDecodeError:
        raise WorkBlocked("artifact_metadata", "GitHub artifact metadata response was not JSON") from None
    if not isinstance(payload, dict):
        raise WorkBlocked("artifact_metadata", "GitHub artifact metadata response was not an object")
    return validate_artifact_metadata(payload, source_sha, ci_run_id, artifact_id)


def verify_archive_against_metadata(path: Path, metadata: dict[str, Any]) -> None:
    digest, size = sha256_file(path)
    if digest != metadata["archive_sha256"] or size != metadata["archive_bytes"]:
        raise WorkBlocked("artifact_metadata_integrity", "Local artifact ZIP does not match GitHub's recorded artifact digest and size")


def _artifact_redirect(artifact_id: str, repository: str, token: str) -> str:
    api_url = f"https://api.github.com/repos/{repository}/actions/artifacts/{artifact_id}/zip"

    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, request, response, code, message, headers, new_url):
            return None

    request = urllib.request.Request(
        api_url,
        headers={"Accept": "application/vnd.github+json", "Authorization": f"Bearer {token}", "X-GitHub-Api-Version": "2022-11-28"},
    )
    opener = urllib.request.build_opener(NoRedirect)
    try:
        with opener.open(request, timeout=60) as response:
            location = response.headers.get("Location")
            if not location:
                raise WorkBlocked("artifact_download", "GitHub artifact API returned no download redirect")
    except urllib.error.HTTPError as exc:
        if exc.code not in {301, 302, 303, 307, 308}:
            raise WorkBlocked("artifact_authentication", f"GitHub artifact request returned HTTP {exc.code}") from None
        location = exc.headers.get("Location")
        if not location:
            raise WorkBlocked("artifact_download", "GitHub artifact redirect did not include a download location") from None
    parsed = urlsplit(location)
    host = (parsed.hostname or "").lower()
    allowed = host == "github.com" or host.endswith(".blob.core.windows.net") or host.endswith(".githubusercontent.com") or host.endswith(".actions.githubusercontent.com")
    if parsed.scheme != "https" or not allowed:
        raise WorkBlocked("artifact_download", "GitHub artifact redirect used an untrusted host or non-HTTPS URL")
    return location


def download_artifact_zip(artifact_id: str, repository: str, token: str, destination: Path) -> None:
    location = _artifact_redirect(artifact_id, repository, token)
    download_host = (urlsplit(location).hostname or "unknown").lower()
    try:
        with urllib.request.urlopen(location, timeout=120) as response, destination.open("wb") as output:
            declared = response.headers.get("Content-Length")
            if declared and int(declared) > MAX_ARTIFACT_BYTES:
                raise WorkBlocked("artifact_size", "Actions artifact exceeds the 2 GiB client limit")
            total = 0
            while True:
                block = response.read(1024 * 1024)
                if not block:
                    break
                total += len(block)
                if total > MAX_ARTIFACT_BYTES:
                    raise WorkBlocked("artifact_size", "Actions artifact exceeded the 2 GiB client limit")
                output.write(block)
    except urllib.error.HTTPError as exc:
        raise WorkBlocked("artifact_download", f"GitHub artifact storage host {download_host} returned HTTP {exc.code}; signed URL omitted") from None
    except urllib.error.URLError as exc:
        reason = str(exc.reason).split("\n", 1)[0][:120]
        raise WorkBlocked("artifact_download", f"GitHub artifact storage host {download_host} could not be reached: {reason}") from None


def extract_verified_pair(archive_path: Path, source_sha: str, destination: Path) -> dict[str, Any]:
    if not HEX_SOURCE_SHA.fullmatch(source_sha):
        raise WorkBlocked("source_lock", "source_sha must be a full lowercase Git commit SHA")
    try:
        archive_sha, archive_bytes = sha256_file(archive_path)
        if archive_bytes <= 0 or archive_bytes > MAX_ARTIFACT_BYTES:
            raise WorkBlocked("artifact_size", "Actions artifact ZIP has an invalid size")
        with zipfile.ZipFile(archive_path) as artifact:
            if artifact.testzip() is not None:
                raise WorkBlocked("artifact_integrity", "GitHub Actions artifact ZIP failed CRC validation")
            members: dict[str, list[zipfile.ZipInfo]] = {}
            for info in artifact.infolist():
                path = PurePosixPath(info.filename)
                if path.is_absolute() or ".." in path.parts or info.is_dir():
                    continue
                base = path.name
                if base in {"app-debug.apk", "app-debug-androidTest.apk", "SHA256SUMS", "model_release_contract.json"}:
                    members.setdefault(base, []).append(info)
            required = {"app-debug.apk", "app-debug-androidTest.apk", "SHA256SUMS", "model_release_contract.json"}
            if not required.issubset(members) or any(len(members[name]) != 1 for name in required):
                raise WorkBlocked("artifact_pair", "Artifact did not contain one App APK, one AndroidTest APK, checksum file, and model contract")
            checksums = {}
            for line in artifact.read(members["SHA256SUMS"][0]).decode("ascii").splitlines():
                parts = line.strip().split()
                if len(parts) == 2 and HEX_SHA256.fullmatch(parts[0]):
                    checksums[parts[1].lstrip("*")] = parts[0]
            contract = json.loads(artifact.read(members["model_release_contract.json"][0]))
            if contract.get("build_sha") != source_sha:
                raise WorkBlocked("artifact_source", "Model release contract build_sha does not match the locked source_sha")
            pair: dict[str, Any] = {"source_sha": source_sha, "archive_sha256": archive_sha, "archive_bytes": archive_bytes}
            for name, label in (("app-debug.apk", "app"), ("app-debug-androidTest.apk", "test")):
                info = members[name][0]
                if info.file_size <= 0 or info.file_size > MAX_APK_BYTES:
                    raise WorkBlocked("artifact_size", f"{name} has an invalid size")
                target = destination / name
                with artifact.open(info) as source, target.open("wb") as output:
                    while True:
                        block = source.read(1024 * 1024)
                        if not block:
                            break
                        output.write(block)
                digest, byte_count = sha256_file(target)
                if checksums.get(name) != digest:
                    raise WorkBlocked("artifact_integrity", f"{name} failed its same-build SHA256SUMS check")
                pair[f"{label}_apk"] = str(target)
                pair[f"{label}_sha256"] = digest
                pair[f"{label}_bytes"] = byte_count
            if source_sha == DEFAULT_SOURCE_SHA and (
                pair["app_sha256"] != BASELINE_APP_SHA256 or pair["app_bytes"] != BASELINE_APP_BYTES
            ):
                raise WorkBlocked("baseline_lock", "Downloaded App APK does not match the locked V1.4 baseline SHA-256 and byte size")
            return pair
    except zipfile.BadZipFile:
        raise WorkBlocked("artifact_integrity", "GitHub Actions artifact is not a valid ZIP archive") from None
    except (UnicodeDecodeError, json.JSONDecodeError, KeyError) as exc:
        raise WorkBlocked("artifact_manifest", f"Artifact checksum or model manifest is invalid: {type(exc).__name__}") from None


class RunnerClient:
    def __init__(self, base_url: str, token: str):
        self.base = base_url.rstrip("/")
        self.parts = urlsplit(self.base)
        if self.parts.scheme != "https" or not self.parts.hostname or self.parts.username or self.parts.password:
            raise WorkBlocked("runner_tls", "QA Runner URL must be an HTTPS origin without embedded credentials")
        self.token = token
        self.tls = ssl.create_default_context()

    def request(self, method: str, path: str, data: bytes | None = None, content_type: str = "application/json") -> tuple[int, bytes, dict[str, str]]:
        connection = http.client.HTTPSConnection(self.parts.hostname, self.parts.port or 443, timeout=120, context=self.tls)
        headers = {"Authorization": f"Bearer {self.token}", "Accept": "application/json", "Cache-Control": "no-store"}
        if data is not None:
            headers["Content-Type"] = content_type
            headers["Content-Length"] = str(len(data))
        try:
            connection.request(method, path, body=data, headers=headers)
            response = connection.getresponse()
            body = response.read()
            return response.status, body, {key.lower(): value for key, value in response.getheaders()}
        except (OSError, ssl.SSLError, http.client.HTTPException) as exc:
            raise WorkBlocked("runner_network", f"QA Runner HTTPS request failed: {type(exc).__name__}") from None
        finally:
            connection.close()

    def upload(self, path: Path) -> dict[str, Any]:
        digest, size = sha256_file(path)
        connection = http.client.HTTPSConnection(self.parts.hostname, self.parts.port or 443, timeout=180, context=self.tls)
        try:
            connection.putrequest("POST", "/api/v1/apk")
            connection.putheader("Authorization", f"Bearer {self.token}")
            connection.putheader("Content-Type", "application/vnd.android.package-archive")
            connection.putheader("Content-Length", str(size))
            connection.endheaders()
            with path.open("rb") as source:
                while True:
                    block = source.read(1024 * 1024)
                    if not block:
                        break
                    connection.send(block)
            response = connection.getresponse()
            body = response.read(64 * 1024)
            if response.status != 201:
                raise WorkBlocked("runner_apk_upload", f"QA Runner APK upload returned HTTP {response.status}")
            payload = json.loads(body)
            if payload.get("sha256") != digest or payload.get("size_bytes") != size:
                raise WorkBlocked("runner_apk_integrity", "Runner upload receipt does not match the local APK hash and size")
            return payload
        except (OSError, ssl.SSLError, http.client.HTTPException) as exc:
            raise WorkBlocked("runner_apk_upload", f"QA Runner APK upload failed: {type(exc).__name__}") from None
        finally:
            connection.close()


def verify_runner_preflight(client: RunnerClient) -> dict[str, Any]:
    try:
        status, body, _ = client.request("GET", "/health")
    except WorkBlocked as exc:
        raise WorkBlocked("runner_tls_or_route", exc.condition) from None
    if status != 200:
        raise WorkBlocked("runner_health", f"QA Runner health returned HTTP {status}")
    try:
        health = json.loads(body)
    except json.JSONDecodeError:
        raise WorkBlocked("runner_health", "QA Runner health response was not JSON") from None
    if health.get("service") != "qa-runner" or health.get("version") != "0.1.3":
        raise WorkBlocked("runner_version", f"Expected fixed-AndroidTest Runner 0.1.3; received {health.get('version')}")
    status, body, _ = client.request("GET", "/api/v1/device")
    if status != 200:
        raise WorkBlocked("runner_authentication", f"Authenticated device discovery returned HTTP {status}")
    try:
        device = json.loads(body)
    except json.JSONDecodeError:
        raise WorkBlocked("runner_device", "Device discovery response was not JSON") from None
    online_emulators = [item for item in device.get("devices", []) if item.get("state") == "device" and item.get("serial", "").startswith("emulator-")]
    if len(online_emulators) != 1 or not device.get("connected") or device.get("selection_error"):
        raise WorkBlocked("runner_device", "Runner did not report exactly one online configured emulator")
    status, body, _ = client.request("GET", "/api/v1/emulator")
    if status != 200:
        raise WorkBlocked("runner_emulator", f"Emulator inspection returned HTTP {status}")
    emulator = json.loads(body)
    if emulator.get("api_level") != "36" or emulator.get("is_emulator") is not True:
        raise WorkBlocked("runner_device", "Unique Runner target is not an API 36 emulator")
    return {"health": health, "device": device, "emulator": emulator}


def _atomic_write_json(path: Path, value: dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(path.suffix + ".tmp")
    with temporary.open("w", encoding="utf-8") as output:
        json.dump(value, output, ensure_ascii=False, sort_keys=True, indent=2)
        output.write("\n")
        output.flush()
        os.fsync(output.fileno())
    os.chmod(temporary, 0o600)
    os.replace(temporary, path)


def _load_or_create_checkpoint(path: Path, pair: dict[str, Any], args: argparse.Namespace, uploads: dict[str, Any]) -> dict[str, Any]:
    locked = {
        "source_sha": args.source_sha,
        "ci_run_id": args.ci_run_id,
        "artifact_id": args.artifact_id,
        "artifact_zip_sha256": pair["archive_sha256"],
        "artifact_zip_bytes": pair["archive_bytes"],
        "app_sha256": pair["app_sha256"],
        "app_bytes": pair["app_bytes"],
        "test_sha256": pair["test_sha256"],
        "test_bytes": pair["test_bytes"],
    }
    if path.is_file():
        try:
            old = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            old = {}
        if old.get("locked") == locked and old.get("job_id") and old.get("uploads"):
            return old
    checkpoint = {
        "schema_version": 1,
        "job_id": str(uuid.uuid4()),
        "locked": locked,
        "uploads": uploads,
        "status": "prepared",
    }
    _atomic_write_json(path, checkpoint)
    return checkpoint


def _verify_evidence_zip(path: Path, job: dict[str, Any], expected: dict[str, Any]) -> dict[str, Any]:
    try:
        with zipfile.ZipFile(path) as archive:
            if archive.testzip() is not None:
                raise WorkBlocked("evidence_zip_integrity", "Runner Evidence ZIP failed CRC validation")
            manifest = json.loads(archive.read("manifest.json"))
            result = json.loads(archive.read("job-result.json"))
            metadata = manifest.get("metadata", {})
            if metadata.get("job_id") != job["job_id"] or metadata.get("source_sha") != expected["source_sha"]:
                raise WorkBlocked("evidence_job_binding", "Evidence manifest does not match the Job ID and source SHA")
            if metadata.get("app_sha256") != expected["app_sha256"] or metadata.get("test_sha256") != expected["test_sha256"]:
                raise WorkBlocked("evidence_apk_binding", "Evidence manifest does not match both APK SHA-256 values")
            if metadata.get("test_class") != FIXED_TEST_CLASS or metadata.get("test_method") != FIXED_TEST_METHOD:
                raise WorkBlocked("evidence_test_identity", "Evidence manifest does not identify the fixed allowlisted AndroidTest method")
            for key in ("ci_run_id", "artifact_id"):
                if key in expected and metadata.get(key) != expected[key]:
                    raise WorkBlocked("evidence_job_binding", f"Evidence manifest does not match {key}")
            for item in manifest.get("artifacts", []):
                name = item.get("name")
                if name not in archive.namelist():
                    raise WorkBlocked("evidence_manifest", "Evidence manifest refers to an absent artifact")
                data = archive.read(name)
                if len(data) != item.get("size_bytes") or hashlib.sha256(data).hexdigest() != item.get("sha256"):
                    raise WorkBlocked("evidence_integrity", f"Evidence artifact checksum failed: {name}")
            if result.get("job_id", job["job_id"]) != job["job_id"] or result.get("source_sha") != expected["source_sha"]:
                raise WorkBlocked("evidence_result_binding", "Structured result does not match the Job ID and source SHA")
            if result.get("app_sha256") != expected["app_sha256"] or result.get("test_sha256") != expected["test_sha256"]:
                raise WorkBlocked("evidence_result_binding", "Structured result does not match the paired APK hashes")
            if result.get("test_class") != FIXED_TEST_CLASS or result.get("test_method") != FIXED_TEST_METHOD:
                raise WorkBlocked("evidence_test_identity", "Structured result does not identify the fixed allowlisted AndroidTest method")
            request_identity = job.get("request")
            if isinstance(request_identity, dict) and (
                request_identity.get("test_class") != FIXED_TEST_CLASS or request_identity.get("test_method") != FIXED_TEST_METHOD
            ):
                raise WorkBlocked("evidence_test_identity", "Runner Job response identifies a different AndroidTest method")
            job_result = job.get("result")
            if isinstance(job_result, dict):
                if job_result.get("status") != result.get("status"):
                    raise WorkBlocked("evidence_result_binding", "Job response and Evidence ZIP disagree on the result status")
                if job_result.get("attempt_id") and job_result.get("attempt_id") != result.get("attempt_id"):
                    raise WorkBlocked("evidence_attempt", "Job response and Evidence ZIP disagree on the Recognition Attempt ID")
            if result.get("status") == "PASS" and result.get("attempt_id") is None:
                raise WorkBlocked("evidence_attempt", "Evidence result has no Recognition Attempt ID")
            if result.get("status") == "PASS":
                required_artifacts = {"screenshot.png", "logcat.txt", "app-evidence.zip", "job-result.json"}
                if not required_artifacts.issubset(set(archive.namelist())):
                    raise WorkBlocked("evidence_manifest", "Passing Job Evidence ZIP is missing screenshot, Logcat, App trace, or result evidence")
                if metadata.get("attempt_id") != result.get("attempt_id"):
                    raise WorkBlocked("evidence_attempt", "Evidence manifest and Job result disagree on the Recognition Attempt ID")
                device = result.get("device")
                if not isinstance(device, dict) or not str(device.get("serial", "")).startswith("emulator-") or device.get("api_level") != "36" or device.get("is_emulator") is not True:
                    raise WorkBlocked("evidence_device", "Passing Job does not identify the unique API 36 emulator used for execution")
                _validate_passing_production_trace(result)
            production_trace = result.get("production_trace")
            if isinstance(production_trace, dict) and result.get("attempt_id") and production_trace.get("attempt_id"):
                if production_trace["attempt_id"] != result["attempt_id"]:
                    raise WorkBlocked("evidence_attempt", "Production trace does not match the Job Recognition Attempt ID")
            return {"manifest": manifest, "result": result}
    except zipfile.BadZipFile:
        raise WorkBlocked("evidence_zip_integrity", "Runner Evidence response is not a valid ZIP") from None
    except KeyError as exc:
        raise WorkBlocked("evidence_manifest", f"Runner Evidence ZIP is missing {exc.args[0]}") from None
    except json.JSONDecodeError:
        raise WorkBlocked("evidence_manifest", "Runner Evidence JSON is invalid") from None


def _validate_passing_production_trace(result: dict[str, Any]) -> None:
    trace = result.get("production_trace")
    attempt = result.get("attempt_id")
    if not isinstance(trace, dict) or not isinstance(attempt, str):
        raise WorkBlocked("evidence_production_trace", "Passing Job has no structured production trace or Attempt ID")
    if trace.get("attempt_id") != attempt:
        raise WorkBlocked("evidence_attempt", "Production trace does not match the Job Recognition Attempt ID")
    if trace.get("validation_errors"):
        raise WorkBlocked("evidence_production_trace", "Passing Job contains production trace validation errors")

    stages = trace.get("scene_stage_timestamps")
    if not isinstance(stages, list) or [row.get("stage") for row in stages if isinstance(row, dict)] != list(FROZEN_STAGE_IDS):
        raise WorkBlocked("evidence_scene_timeline", "Passing Job does not contain the ordered frozen 13-stage production timeline")
    if len(stages) != len(FROZEN_STAGE_IDS):
        raise WorkBlocked("evidence_scene_timeline", "Passing Job production timeline contains an unexpected stage count")
    for row in stages:
        if not isinstance(row, dict) or row.get("attempt_id") != attempt:
            raise WorkBlocked("evidence_attempt", "A production scene stage has a different or missing Attempt ID")
        duration = row.get("duration_ms")
        required = row.get("required_duration_ms")
        if not isinstance(duration, (int, float)) or not isinstance(required, (int, float)) or duration != required:
            raise WorkBlocked("evidence_scene_timeline", "A frozen production scene stage does not meet its required duration")

    branches = trace.get("model_branches")
    if not isinstance(branches, dict):
        raise WorkBlocked("evidence_model_timing", "Passing Job has no model branch timing evidence")
    for name in ("detector", "classifier", "slimsam"):
        branch = branches.get(name)
        if not isinstance(branch, dict) or not isinstance(branch.get("start_uptime_ms"), (int, float)) or not isinstance(branch.get("end_uptime_ms"), (int, float)) or branch["end_uptime_ms"] <= branch["start_uptime_ms"]:
            raise WorkBlocked("evidence_model_timing", f"Passing Job has invalid {name} model timing evidence")
    if not isinstance(trace.get("classifier_slim_sam_parallel_overlap_ms"), (int, float)) or trace["classifier_slim_sam_parallel_overlap_ms"] <= 0:
        raise WorkBlocked("evidence_model_timing", "Passing Job does not prove Classifier and SlimSAM overlapped")

    mask = trace.get("mask")
    if not isinstance(mask, dict) or mask.get("status") != "PASS" or not HEX_SHA256.fullmatch(str(mask.get("sha256", ""))) or mask.get("sha256") != mask.get("artifact_sha256_from_attempt_log"):
        raise WorkBlocked("evidence_mask", "Passing Job does not bind the real Mask hash to the production attempt")
    fish_path = trace.get("fish_path")
    if not isinstance(fish_path, dict) or not fish_path.get("fish_path_id") or fish_path.get("fish_path_id") != fish_path.get("return_path_id") or not fish_path.get("first_draw_observed") or not fish_path.get("first_draw_receipts"):
        raise WorkBlocked("evidence_fishpath", "Passing Job does not prove FishPath identity and first render")

    stable = trace.get("fish_body_stable_stage")
    if not isinstance(stable, dict) or stable.get("stage") != "FISH_GOLD_PEAK" or stable.get("duration_ms", 0) < 1000 or stable.get("name_reveal_start_ms", 0) < stable.get("start_ms", 0) + 1000:
        raise WorkBlocked("evidence_scene_timeline", "Passing Job does not prove one second of fish-body stability before name reveal")
    handoff = trace.get("result_handoff_events")
    if not isinstance(handoff, list) or [row.get("substage") for row in handoff if isinstance(row, dict)] != list(FROZEN_HANDOFF_STAGES) or len(handoff) != len(FROZEN_HANDOFF_STAGES):
        raise WorkBlocked("evidence_result_handoff", "Passing Job does not contain the ordered five-stage Result handoff")
    for row in handoff:
        if not isinstance(row, dict) or row.get("attempt_id") != attempt or row.get("accepted") is not True:
            raise WorkBlocked("evidence_attempt", "A Result handoff event is unaccepted or belongs to a different Attempt")
    name_event = handoff[0]
    if name_event.get("glyph_name_stable") is not True or not isinstance(name_event.get("glyph_name"), str) or not name_event["glyph_name"].strip() or name_event.get("glyph_reveal_rendered") is not True:
        raise WorkBlocked("evidence_result_handoff", "Passing Job does not prove a rendered stable Chinese species name")
    if not re.search(r"[\u3400-\u9fff]", name_event["glyph_name"]):
        raise WorkBlocked("evidence_result_handoff", "Passing Job species name is not evidenced in Chinese")
    navigation = trace.get("result_navigation")
    if not isinstance(navigation, dict) or navigation.get("status") != "PASS" or not trace.get("result_first_visible_elapsed_realtime_ns"):
        raise WorkBlocked("evidence_result_navigation", "Passing Job does not prove production Result first visibility")
    qualification = trace.get("qualification_check_status")
    if not isinstance(qualification, dict) or not qualification or any(value != "PASS" for value in qualification.values()):
        raise WorkBlocked("evidence_qualification", "Passing Job has missing or failing production qualification checks")


def run_work(args: argparse.Namespace) -> dict[str, Any]:
    root = Path(__file__).resolve().parents[2]
    checkpoint_path = Path(args.checkpoint) if args.checkpoint else root / "work" / "qa_runner_api36_job.json"
    if not HEX_SOURCE_SHA.fullmatch(args.source_sha):
        raise WorkBlocked("source_lock", "source_sha must be a full lowercase Git commit SHA")
    github_token = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN")
    if not github_token:
        raise WorkBlocked("artifact_authentication", "GH_TOKEN/GITHUB_TOKEN is not injected for exact Actions artifact metadata verification")
    artifact_metadata = fetch_artifact_metadata(args.source_sha, args.ci_run_id, args.artifact_id, github_token)
    pair: dict[str, Any]
    with tempfile.TemporaryDirectory(prefix="yujian-v14-api36-") as temporary:
        temp = Path(temporary)
        artifact_path = temp / "actions-artifact.zip"
        artifact_origin = "github_actions"
        chunk_info: dict[str, Any] | None = None
        if args.artifact_zip:
            artifact_path = Path(args.artifact_zip).expanduser().resolve()
            if not artifact_path.is_file():
                raise WorkBlocked("artifact_local_input", "--artifact-zip must point to an existing local ZIP file")
            artifact_origin = "local_zip"
        elif args.chunk_manifest:
            manifest_path = Path(args.chunk_manifest).expanduser().resolve()
            chunk_info = reassemble_chunk_manifest(manifest_path, artifact_path, args.source_sha, args.ci_run_id, args.artifact_id)
            artifact_origin = "library_chunks"
        else:
            download_artifact_zip(args.artifact_id, DEFAULT_REPOSITORY, github_token, artifact_path)
        verify_archive_against_metadata(artifact_path, artifact_metadata)
        pair = extract_verified_pair(artifact_path, args.source_sha, temp)
        pair["artifact_origin"] = artifact_origin
        if chunk_info is not None and (pair["archive_sha256"], pair["archive_bytes"]) != (chunk_info["archive_sha256"], chunk_info["archive_bytes"]):
            raise WorkBlocked("artifact_integrity", "Chunk manifest and verified archive metadata disagree")

        token = os.environ.get("QA_RUNNER_TOKEN")
        if not token:
            checkpoint = {
                "schema_version": 1,
                "job_id": None,
                "locked": {
                    "source_sha": args.source_sha,
                    "ci_run_id": args.ci_run_id,
                    "artifact_id": args.artifact_id,
                    "artifact_origin": artifact_origin,
                    "artifact_zip_sha256": pair["archive_sha256"],
                    "artifact_zip_bytes": pair["archive_bytes"],
                    "app_sha256": pair["app_sha256"],
                    "app_bytes": pair["app_bytes"],
                    "test_sha256": pair["test_sha256"],
                    "test_bytes": pair["test_bytes"],
                },
                "status": "blocked_runner_authentication",
            }
            _atomic_write_json(checkpoint_path, checkpoint)
            raise WorkBlocked("runner_authentication", "QA_RUNNER_TOKEN is not securely injected; Runner was not called")

        client = RunnerClient(DEFAULT_RUNNER_URL, token)
        preflight = verify_runner_preflight(client)
        old = {}
        if checkpoint_path.is_file():
            try:
                old = json.loads(checkpoint_path.read_text(encoding="utf-8"))
            except (OSError, json.JSONDecodeError):
                old = {}
        locked = {
            "source_sha": args.source_sha,
            "ci_run_id": args.ci_run_id,
            "artifact_id": args.artifact_id,
            "artifact_zip_sha256": pair["archive_sha256"],
            "artifact_zip_bytes": pair["archive_bytes"],
            "app_sha256": pair["app_sha256"],
            "app_bytes": pair["app_bytes"],
            "test_sha256": pair["test_sha256"],
            "test_bytes": pair["test_bytes"],
        }
        if old.get("locked") == locked and old.get("job_id"):
            checkpoint = old
            status, body, _ = client.request("GET", f"/api/v1/recognition-result-handoff/jobs/{checkpoint['job_id']}")
            if status == 404:
                checkpoint["status"] = "job_not_found_reusing_idempotency_key"
                uploads = checkpoint.get("uploads", {})
                job_payload = {
                    "job_id": checkpoint["job_id"],
                    "source_sha": args.source_sha,
                    "ci_run_id": args.ci_run_id,
                    "artifact_id": args.artifact_id,
                    "app_upload_id": uploads.get("app_upload_id"),
                    "app_sha256": pair["app_sha256"],
                    "test_upload_id": uploads.get("test_upload_id"),
                    "test_sha256": pair["test_sha256"],
                }
                if not job_payload["app_upload_id"] or not job_payload["test_upload_id"]:
                    raise WorkBlocked("job_checkpoint", "Saved idempotency key has no matching Runner uploads")
                status, body, _ = client.request("POST", "/api/v1/recognition-result-handoff/jobs", json.dumps(job_payload).encode(), "application/json")
                if status not in {200, 202}:
                    raise WorkBlocked("runner_job_start", f"Resuming the same idempotency key returned HTTP {status}")
                job = json.loads(body)
            elif status != 200:
                raise WorkBlocked("runner_job_query", f"Querying the same Job ID returned HTTP {status}")
            else:
                job = json.loads(body)
        else:
            app_upload = client.upload(Path(pair["app_apk"]))
            test_upload = client.upload(Path(pair["test_apk"]))
            uploads = {"app_upload_id": app_upload["upload_id"], "test_upload_id": test_upload["upload_id"]}
            checkpoint = _load_or_create_checkpoint(checkpoint_path, pair, args, uploads)
            job_payload = {
                "job_id": checkpoint["job_id"],
                "source_sha": args.source_sha,
                "ci_run_id": args.ci_run_id,
                "artifact_id": args.artifact_id,
                "app_upload_id": uploads["app_upload_id"],
                "app_sha256": pair["app_sha256"],
                "test_upload_id": uploads["test_upload_id"],
                "test_sha256": pair["test_sha256"],
            }
            status, body, _ = client.request("POST", "/api/v1/recognition-result-handoff/jobs", json.dumps(job_payload).encode(), "application/json")
            if status not in {200, 202}:
                raise WorkBlocked("runner_job_start", f"Fixed AndroidTest Job submission returned HTTP {status}")
            job = json.loads(body)

        checkpoint.update(status=job.get("status", "queued"), preflight=preflight, locked=locked)
        if job.get("status") not in {"completed", "failed"}:
            _atomic_write_json(checkpoint_path, checkpoint)
            deadline = time.monotonic() + 45 * 60
            while time.monotonic() < deadline:
                time.sleep(3)
                status, body, _ = client.request("GET", f"/api/v1/recognition-result-handoff/jobs/{checkpoint['job_id']}")
                if status != 200:
                    raise WorkBlocked("runner_job_query", f"Querying the same Job ID returned HTTP {status}")
                job = json.loads(body)
                checkpoint["status"] = job.get("status")
                _atomic_write_json(checkpoint_path, checkpoint)
                if job.get("status") in {"completed", "failed"}:
                    break
            else:
                raise WorkBlocked("runner_job_timeout", f"Job {checkpoint['job_id']} is still queryable; rerun the client to resume the same Job")

        if not job.get("evidence_id"):
            checkpoint.update(status=job.get("status"), result=job.get("result"), evidence_id=None)
            _atomic_write_json(checkpoint_path, checkpoint)
            return {"job": job, "pair": {key: value for key, value in pair.items() if key != "app_apk" and key != "test_apk"}, "preflight": preflight, "evidence": None}
        evidence_url = job.get("evidence_url") or f"/api/v1/evidence/{job['evidence_id']}.zip"
        status, evidence_bytes, _ = client.request("GET", evidence_url)
        if status != 200:
            raise WorkBlocked("runner_evidence_download", f"Evidence ZIP download returned HTTP {status}")
        evidence_path = checkpoint_path.parent / f"evidence-{checkpoint['job_id']}.zip"
        evidence_path.parent.mkdir(parents=True, exist_ok=True)
        evidence_path.write_bytes(evidence_bytes)
        os.chmod(evidence_path, 0o600)
        validation = _verify_evidence_zip(evidence_path, job, locked)
        checkpoint.update(status=job["status"], result=validation["result"], evidence_id=job["evidence_id"], evidence_zip=str(evidence_path))
        _atomic_write_json(checkpoint_path, checkpoint)
        return {
            "job": job,
            "pair": {key: value for key, value in pair.items() if key != "app_apk" and key != "test_apk"},
            "preflight": preflight,
            "evidence": {"path": str(evidence_path), "bytes": evidence_path.stat().st_size, "sha256": sha256_file(evidence_path)[0], "attempt_id": validation["result"].get("attempt_id")},
            "result": validation["result"],
        }


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-sha", default=DEFAULT_SOURCE_SHA)
    parser.add_argument("--ci-run-id", default=DEFAULT_CI_RUN_ID)
    parser.add_argument("--artifact-id", default=DEFAULT_ARTIFACT_ID)
    artifact_input = parser.add_mutually_exclusive_group()
    artifact_input.add_argument("--artifact-zip", help="Use an existing local Actions artifact ZIP; embedded provenance and APK hashes remain mandatory")
    artifact_input.add_argument("--chunk-manifest", help="Reassemble locally available Library chunks from a verified JSON manifest")
    parser.add_argument("--checkpoint")
    parser.add_argument("--poll-only", action="store_true", help="Query the stored Job ID without downloading, uploading, or starting a Job")
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(sys.argv[1:] if argv is None else argv)
    if args.poll_only:
        root = Path(__file__).resolve().parents[2]
        path = Path(args.checkpoint) if args.checkpoint else root / "work" / "qa_runner_api36_job.json"
        if not path.is_file():
            print(json.dumps({"result": "BLOCKED", "failure_point": "job_checkpoint", "condition": "No saved Job ID exists"}, ensure_ascii=False))
            return 2
        try:
            checkpoint = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            print(json.dumps({"result": "BLOCKED", "failure_point": "job_checkpoint", "condition": "Saved Job checkpoint is unreadable"}, ensure_ascii=False))
            return 2
        job_id = checkpoint.get("job_id")
        token = os.environ.get("QA_RUNNER_TOKEN")
        if not job_id or not token:
            print(json.dumps({"result": "BLOCKED", "failure_point": "runner_authentication", "condition": "Job ID or QA_RUNNER_TOKEN is unavailable"}, ensure_ascii=False))
            return 2
        client = RunnerClient(DEFAULT_RUNNER_URL, token)
        status, body, _ = client.request("GET", f"/api/v1/recognition-result-handoff/jobs/{job_id}")
        print(json.dumps({"http_status": status, "job": json.loads(body) if status == 200 else None, "job_id": job_id}, ensure_ascii=False))
        return 0 if status == 200 else 2
    try:
        receipt = run_work(args)
        print(json.dumps(receipt, ensure_ascii=False, sort_keys=True))
        return 0 if receipt.get("job", {}).get("status") == "completed" else 3
    except WorkBlocked as exc:
        print(json.dumps({"result": "BLOCKED", "failure_point": exc.point, "condition": str(exc)}, ensure_ascii=False, sort_keys=True))
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
