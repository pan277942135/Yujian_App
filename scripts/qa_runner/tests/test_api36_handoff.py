from __future__ import annotations

import hashlib
import importlib.util
import io
import json
import tempfile
import unittest
import zipfile
from pathlib import Path


SCRIPT = Path(__file__).resolve().parents[1] / "api36_handoff.py"
SPEC = importlib.util.spec_from_file_location("api36_handoff", SCRIPT)
api36_handoff = importlib.util.module_from_spec(SPEC)
assert SPEC and SPEC.loader
SPEC.loader.exec_module(api36_handoff)


class WorkClientTests(unittest.TestCase):
    def test_extracts_and_verifies_same_run_pair(self):
        app = self.apk(b"app")
        test = self.apk(b"android-test")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            artifact = root / "artifact.zip"
            output = root / "out"
            output.mkdir()
            app_sha = hashlib.sha256(app).hexdigest()
            test_sha = hashlib.sha256(test).hexdigest()
            with zipfile.ZipFile(artifact, "w") as archive:
                archive.writestr("app-debug.apk", app)
                archive.writestr("app-debug-androidTest.apk", test)
                archive.writestr("SHA256SUMS", f"{app_sha}  app-debug.apk\n{test_sha}  app-debug-androidTest.apk\n")
                archive.writestr("model_release_contract.json", json.dumps({"build_sha": "a" * 40}))
            pair = api36_handoff.extract_verified_pair(artifact, "a" * 40, output)
            self.assertEqual(pair["app_sha256"], app_sha)
            self.assertEqual(pair["test_sha256"], test_sha)
            self.assertEqual(pair["app_bytes"], len(app))
            self.assertEqual(pair["test_bytes"], len(test))

    def test_rejects_artifact_from_a_different_source_sha(self):
        app = self.apk(b"app")
        test = self.apk(b"test")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            artifact = root / "artifact.zip"
            app_sha, test_sha = hashlib.sha256(app).hexdigest(), hashlib.sha256(test).hexdigest()
            with zipfile.ZipFile(artifact, "w") as archive:
                archive.writestr("app-debug.apk", app)
                archive.writestr("app-debug-androidTest.apk", test)
                archive.writestr("SHA256SUMS", f"{app_sha}  app-debug.apk\n{test_sha}  app-debug-androidTest.apk\n")
                archive.writestr("model_release_contract.json", json.dumps({"build_sha": "b" * 40}))
            with self.assertRaises(api36_handoff.WorkBlocked) as raised:
                api36_handoff.extract_verified_pair(artifact, "a" * 40, root)
            self.assertEqual(raised.exception.point, "artifact_source")

    def test_reassembles_verified_library_chunks_in_index_order(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            archive = self.artifact_zip(root, b"app-v14", b"test-v14", "a" * 40)
            data = archive.read_bytes()
            pieces = [data[:17], data[17:81], data[81:]]
            rows = []
            for index, piece in enumerate(pieces):
                path = root / f"chunk-{index:04d}.part"
                path.write_bytes(piece)
                rows.append({
                    "index": index, "path": path.name, "size_bytes": len(piece),
                    "sha256": hashlib.sha256(piece).hexdigest(),
                })
            manifest = root / "library-chunks.json"
            manifest.write_text(json.dumps({
                "schema_version": 1,
                "artifact": {
                    "repository": api36_handoff.DEFAULT_REPOSITORY,
                    "source_sha": "a" * 40,
                    "ci_run_id": "47026650336",
                    "artifact_id": "15682369566",
                    "archive_size_bytes": len(data),
                    "archive_sha256": hashlib.sha256(data).hexdigest(),
                },
                "chunks": list(reversed(rows)),
            }), encoding="utf-8")
            assembled = root / "assembled.zip"
            result = api36_handoff.reassemble_chunk_manifest(
                manifest, assembled, "a" * 40, "47026650336", "15682369566",
            )
            self.assertEqual(assembled.read_bytes(), data)
            self.assertEqual(result["archive_sha256"], hashlib.sha256(data).hexdigest())
            self.assertEqual(result["chunk_count"], 3)
            output = root / "out"
            output.mkdir()
            pair = api36_handoff.extract_verified_pair(assembled, "a" * 40, output)
            self.assertEqual(pair["app_bytes"], len(self.apk(b"app-v14")))
            self.assertEqual(pair["test_bytes"], len(self.apk(b"test-v14")))

    def test_binds_artifact_metadata_to_run_source_and_artifact_id(self):
        metadata = api36_handoff.validate_artifact_metadata(
            self.artifact_metadata(), "a" * 40, "47026650336", "15682369566",
        )
        self.assertEqual(metadata["archive_sha256"], "d" * 64)
        self.assertEqual(metadata["archive_bytes"], 1234)
        altered = self.artifact_metadata()
        altered["workflow_run"]["head_sha"] = "b" * 40
        with self.assertRaises(api36_handoff.WorkBlocked) as raised:
            api36_handoff.validate_artifact_metadata(altered, "a" * 40, "47026650336", "15682369566")
        self.assertEqual(raised.exception.point, "artifact_metadata_identity")

    def test_rejects_local_zip_that_differs_from_github_digest_or_size(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "artifact.zip"
            path.write_bytes(b"zip")
            metadata = {"archive_sha256": hashlib.sha256(b"other").hexdigest(), "archive_bytes": 5}
            with self.assertRaises(api36_handoff.WorkBlocked) as raised:
                api36_handoff.verify_archive_against_metadata(path, metadata)
            self.assertEqual(raised.exception.point, "artifact_metadata_integrity")

    def test_same_job_checkpoint_survives_artifact_input_route_change(self):
        with tempfile.TemporaryDirectory() as directory:
            args = api36_handoff.parse_args([])
            checkpoint = Path(directory) / "job.json"
            pair = {
                "source_sha": args.source_sha, "app_sha256": "1" * 64, "app_bytes": 123,
                "test_sha256": "2" * 64, "test_bytes": 456,
                "archive_sha256": "3" * 64, "archive_bytes": 789,
                "artifact_origin": "local_zip",
            }
            uploads = {"app_upload_id": "app-upload", "test_upload_id": "test-upload"}
            first = api36_handoff._load_or_create_checkpoint(checkpoint, pair, args, uploads)
            pair["artifact_origin"] = "library_chunks"
            resumed = api36_handoff._load_or_create_checkpoint(checkpoint, pair, args, uploads)
            self.assertEqual(resumed["job_id"], first["job_id"])
            self.assertEqual(resumed["locked"], first["locked"])

    def test_rejects_library_chunk_with_wrong_hash(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            archive = self.artifact_zip(root, b"app", b"test", "a" * 40)
            chunk = root / "chunk.part"
            chunk.write_bytes(archive.read_bytes())
            manifest = root / "library-chunks.json"
            manifest.write_text(json.dumps({
                "schema_version": 1,
                "artifact": {
                    "repository": api36_handoff.DEFAULT_REPOSITORY,
                    "source_sha": "a" * 40,
                    "ci_run_id": "47026650336",
                    "artifact_id": "15682369566",
                    "archive_size_bytes": chunk.stat().st_size,
                    "archive_sha256": hashlib.sha256(chunk.read_bytes()).hexdigest(),
                },
                "chunks": [{"index": 0, "path": chunk.name, "size_bytes": chunk.stat().st_size, "sha256": "0" * 64}],
            }), encoding="utf-8")
            with self.assertRaises(api36_handoff.WorkBlocked) as raised:
                api36_handoff.reassemble_chunk_manifest(manifest, root / "assembled.zip", "a" * 40, "47026650336", "15682369566")
            self.assertEqual(raised.exception.point, "artifact_chunk_integrity")

    def test_rejects_library_chunk_manifest_for_different_artifact_identity(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            manifest = root / "library-chunks.json"
            manifest.write_text(json.dumps({
                "schema_version": 1,
                "artifact": {
                    "repository": api36_handoff.DEFAULT_REPOSITORY,
                    "source_sha": "b" * 40,
                    "ci_run_id": "47026650336",
                    "artifact_id": "15682369566",
                    "archive_size_bytes": 1,
                    "archive_sha256": "0" * 64,
                },
                "chunks": [{"index": 0, "path": "missing", "size_bytes": 1, "sha256": "0" * 64}],
            }), encoding="utf-8")
            with self.assertRaises(api36_handoff.WorkBlocked) as raised:
                api36_handoff.reassemble_chunk_manifest(manifest, root / "assembled.zip", "a" * 40, "47026650336", "15682369566")
            self.assertEqual(raised.exception.point, "artifact_chunk_identity")

    def test_verifies_job_bound_evidence_zip(self):
        job_id = "b3a5ac1a-3153-4ab2-93d4-e08bd1e358c4"
        expected = {
            "source_sha": "a" * 40, "ci_run_id": "47026650336", "artifact_id": "15682369566",
            "app_sha256": "1" * 64, "test_sha256": "2" * 64,
        }
        result = self.passing_result(job_id, expected)
        stream = self.evidence_zip(job_id, expected, result)
        job = {
            "job_id": job_id,
            "request": {
                "test_class": api36_handoff.FIXED_TEST_CLASS,
                "test_method": api36_handoff.FIXED_TEST_METHOD,
            },
            "result": {"status": "PASS", "attempt_id": "attempt-1"},
        }
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "evidence.zip"
            path.write_bytes(stream)
            validated = api36_handoff._verify_evidence_zip(path, job, expected)
        self.assertEqual(validated["result"]["attempt_id"], "attempt-1")
        self.assertEqual(validated["result"]["production_trace"]["fish_path"]["fish_path_id"], "fish-path-1")

    def test_rejects_passing_evidence_when_stage_attempt_identity_differs(self):
        job_id = "b3a5ac1a-3153-4ab2-93d4-e08bd1e358c4"
        expected = {
            "source_sha": "a" * 40, "ci_run_id": "47026650336", "artifact_id": "15682369566",
            "app_sha256": "1" * 64, "test_sha256": "2" * 64,
        }
        result = self.passing_result(job_id, expected)
        result["production_trace"]["scene_stage_timestamps"][0]["attempt_id"] = "other-attempt"
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "evidence.zip"
            path.write_bytes(self.evidence_zip(job_id, expected, result))
            with self.assertRaises(api36_handoff.WorkBlocked) as raised:
                api36_handoff._verify_evidence_zip(path, {"job_id": job_id}, expected)
        self.assertEqual(raised.exception.point, "evidence_attempt")

    def test_rejects_evidence_for_a_different_androidtest_method(self):
        job_id = "b3a5ac1a-3153-4ab2-93d4-e08bd1e358c4"
        expected = {
            "source_sha": "a" * 40, "ci_run_id": "47026650336", "artifact_id": "15682369566",
            "app_sha256": "1" * 64, "test_sha256": "2" * 64,
        }
        result = self.passing_result(job_id, expected)
        result["test_method"] = "arbitrary.Test#method"
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "evidence.zip"
            path.write_bytes(self.evidence_zip(job_id, expected, result))
            with self.assertRaises(api36_handoff.WorkBlocked) as raised:
                api36_handoff._verify_evidence_zip(path, {"job_id": job_id}, expected)
        self.assertEqual(raised.exception.point, "evidence_test_identity")

    @staticmethod
    def passing_result(job_id, expected):
        attempt = "attempt-1"
        duration_ms = [0, 350, 600, 125, 125, 450, 450, 450, 1000, 350, 850, 800, 450]
        stages = []
        cursor = 1000
        for stage, duration in zip(api36_handoff.FROZEN_STAGE_IDS, duration_ms):
            stages.append({
                "stage": stage, "attempt_id": attempt, "start_ms": cursor,
                "end_ms": cursor + duration, "duration_ms": duration, "required_duration_ms": duration,
            })
            cursor += duration
        fish_gold = next(row for row in stages if row["stage"] == "FISH_GOLD_PEAK")
        name_reveal = next(row for row in stages if row["stage"] == "SPECIES_NAME_REVEAL")
        trace = {
            "attempt_id": attempt,
            "validation_errors": [],
            "photo_first_frame_timestamp_ms": 1000,
            "model_branches": {
                "detector": {"start_uptime_ms": 1000, "end_uptime_ms": 1200},
                "classifier": {"start_uptime_ms": 1300, "end_uptime_ms": 1800},
                "slimsam": {"start_uptime_ms": 1320, "end_uptime_ms": 1900},
            },
            "classifier_slim_sam_parallel_overlap_ms": 480,
            "scene_stage_timestamps": stages,
            "mask": {"sha256": "a" * 64, "artifact_sha256_from_attempt_log": "a" * 64, "status": "PASS"},
            "fish_path": {
                "fish_path_id": "fish-path-1", "return_path_id": "fish-path-1",
                "first_draw_observed": True, "first_draw_receipts": [{"receipt": "CONTOUR_RENDER_RECEIPT", "attempt_id": attempt}],
            },
            "fish_body_stable_stage": {
                "stage": "FISH_GOLD_PEAK", "start_ms": fish_gold["start_ms"],
                "duration_ms": fish_gold["duration_ms"], "required_duration_ms": 1000,
                "name_reveal_start_ms": name_reveal["start_ms"],
            },
            "result_handoff_events": [{
                "substage": stage, "attempt_id": attempt, "accepted": True,
                "glyph_name": "测试鱼", "glyph_name_stable": True, "glyph_reveal_rendered": True,
            } for stage in api36_handoff.FROZEN_HANDOFF_STAGES],
            "result_navigation": {"status": "PASS"},
            "result_first_visible_elapsed_realtime_ns": 10_000_000_000,
            "qualification_check_status": {"T04_DETECTOR": "PASS"},
        }
        return {
            "job_id": job_id, "source_sha": expected["source_sha"],
            "app_sha256": expected["app_sha256"], "test_sha256": expected["test_sha256"],
            "attempt_id": attempt, "status": "PASS", "production_trace": trace,
            "test_class": api36_handoff.FIXED_TEST_CLASS, "test_method": api36_handoff.FIXED_TEST_METHOD,
            "device": {"serial": "emulator-5554", "api_level": "36", "is_emulator": True},
        }

    @staticmethod
    def evidence_zip(job_id, expected, result):
        artifacts = {
            "job-result.json": json.dumps(result).encode(),
            "screenshot.png": b"png-evidence",
            "logcat.txt": b"logcat-evidence",
            "app-evidence.zip": b"app-trace-evidence",
        }
        manifest = {
            "metadata": {
                "job_id": job_id, "source_sha": expected["source_sha"],
                "ci_run_id": expected["ci_run_id"], "artifact_id": expected["artifact_id"],
                "app_sha256": expected["app_sha256"], "test_sha256": expected["test_sha256"],
                "test_class": api36_handoff.FIXED_TEST_CLASS,
                "test_method": api36_handoff.FIXED_TEST_METHOD,
                "attempt_id": result.get("attempt_id"),
            },
            "artifacts": [{
                "name": name, "size_bytes": len(data), "sha256": hashlib.sha256(data).hexdigest(),
            } for name, data in artifacts.items()],
        }
        stream = io.BytesIO()
        with zipfile.ZipFile(stream, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("manifest.json", json.dumps(manifest))
            for name, data in artifacts.items():
                archive.writestr(name, data)
        return stream.getvalue()

    @staticmethod
    def apk(contents: bytes) -> bytes:
        stream = io.BytesIO()
        with zipfile.ZipFile(stream, "w") as archive:
            archive.writestr("AndroidManifest.xml", contents)
        return stream.getvalue()

    @classmethod
    def artifact_zip(cls, root: Path, app_contents: bytes, test_contents: bytes, source_sha: str) -> Path:
        app, test = cls.apk(app_contents), cls.apk(test_contents)
        app_sha, test_sha = hashlib.sha256(app).hexdigest(), hashlib.sha256(test).hexdigest()
        path = root / "artifact.zip"
        with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("app-debug.apk", app)
            archive.writestr("app-debug-androidTest.apk", test)
            archive.writestr("SHA256SUMS", f"{app_sha}  app-debug.apk\n{test_sha}  app-debug-androidTest.apk\n")
            archive.writestr("model_release_contract.json", json.dumps({"build_sha": source_sha}))
        return path

    @staticmethod
    def artifact_metadata():
        return {
            "id": 15682369566,
            "name": "YuJian-runtime-apks-" + "a" * 40 + "-MODEL_CROP_M1_v0.2",
            "size_in_bytes": 1234,
            "expired": False,
            "digest": "sha256:" + "d" * 64,
            "workflow_run": {"id": 47026650336, "head_sha": "a" * 40},
        }


if __name__ == "__main__":
    unittest.main()
