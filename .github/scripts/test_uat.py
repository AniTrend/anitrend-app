"""Consumer-visible acceptance and evidence-boundary regressions for uat.py."""

import importlib.util
import json
import os
import struct
from contextlib import nullcontext
import tempfile
from types import SimpleNamespace
import unittest
import zlib
from unittest.mock import patch
from pathlib import Path

SPEC = importlib.util.spec_from_file_location("uat", Path(__file__).with_name("uat.py"))
uat = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(uat)


def instrumentation_output(codes, declared=None, summary=True):
    declared = len(codes) if declared is None else declared
    lines = []
    for index, code in enumerate(codes, 1):
        for value in (1, code):
            lines.extend([
                "INSTRUMENTATION_STATUS: class=example.JourneyTest",
                f"INSTRUMENTATION_STATUS: test=scenario{index}",
                f"INSTRUMENTATION_STATUS: numtests={declared}",
                f"INSTRUMENTATION_STATUS: current={index}",
                f"INSTRUMENTATION_STATUS_CODE: {value}",
            ])
    if summary:
        lines.extend([f"OK ({len(codes)} tests)", "INSTRUMENTATION_CODE: -1"])
    return "\n".join(lines)


def png_bytes():
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">2I5B", 1, 1, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(b"\0\0\0\0")) + chunk(b"IEND", b"")


class InstrumentationVerdictTest(unittest.TestCase):
    def test_complete_results_keep_passed_and_skipped_counts_separate(self):
        result = uat.parse_instrumentation(instrumentation_output([0, -4]), 0, {"example.JourneyTest.scenario2"})
        self.assertEqual("PASS", result["status"])
        self.assertEqual((2, 1, 0, 1), tuple(result[key] for key in ("tests", "passed", "failed", "skipped")))

    def test_shell_zero_does_not_hide_a_failed_case(self):
        result = uat.parse_instrumentation(instrumentation_output([0, -2]), 0, set())
        self.assertEqual("FAIL", result["status"])
        self.assertEqual(1, result["failed"])

    def test_truncated_run_is_not_green(self):
        result = uat.parse_instrumentation(instrumentation_output([0] * 66, declared=235, summary=False), 0, set())
        self.assertEqual("BLOCKED", result["status"])
        self.assertEqual(235, result["declared"])
        self.assertEqual(66, result["tests"])

    def test_unapproved_skip_and_empty_selection_block_acceptance(self):
        result = uat.parse_instrumentation(instrumentation_output([-4]), 0, set())
        self.assertEqual("BLOCKED", result["status"])
        self.assertEqual("BLOCKED", uat.parse_instrumentation("OK (0 tests)\nINSTRUMENTATION_CODE: -1", 0, set())["status"])

    def test_nonzero_runner_exit_cannot_pass(self):
        result = uat.parse_instrumentation(instrumentation_output([0]), 1, set())
        self.assertNotEqual("PASS", result["status"])


class AcceptanceGateTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        (self.root / "screen.png").write_bytes(png_bytes())
        (self.root / "app.log").write_text("Observed application log\n")
        evidence = [uat.evidence_record(self.root, self.root / name, reviewed=True) for name in ("screen.png", "app.log")]
        instrument_log = self.root / "instrumentation-01.log"
        instrument_log.write_text(instrumentation_output([0, 0]))
        instrument = {
            "scope": "full",
            "path": instrument_log.name,
            "sha256": uat.digest(instrument_log),
            **uat.parse_instrumentation(instrument_log.read_text(), 0, set()),
        }
        self.build = {"sourceFingerprint": "current", "checks": {"status": "PASS"}, "flavors": {"app": {"apkSha256": "app-sha"}, "github": {"apkSha256": "github-sha"}}}
        self.run = {
            "sourceFingerprint": "current",
            "flavor": "app",
            "artifact": {"sha256": "app-sha"},
            "dataEpoch": 1,
            "checkpoints": [{**item, "producer": "capture" if item["kind"] == "screenshot" else "log", "dataEpoch": 1} for item in evidence],
            "selectedJourneys": ["account"],
            "plan": {"packageName": "com.mxt.anitrend", "requireFullInstrumentation": True, "approvedExclusions": []},
            "journeys": [{"id": "account", "status": "PASS", "dataEpoch": 1, "observation": "Draft remained intact and was discarded", "evidence": evidence, "attempts": []}],
            "instrumentation": [instrument],
        }
        self.plan_path = self.root / "journeys.json"
        self.plan_path.write_text(json.dumps(self.run["plan"]))
        self.run["planSource"] = {"path": str(self.plan_path.resolve()), "sha256": uat.digest(self.plan_path)}

    def verdict(self):
        return uat.acceptance_verdict(self.run, self.build, "current", self.root)

    def run_operation(self, command, responses=None, **options):
        build_path = self.root / "build.json"
        run_path = self.root / "run.json"
        self.run["buildRecord"] = str(build_path)
        self.run.setdefault("serial", "test-device")
        uat.save_json(build_path, self.build)
        uat.save_json(run_path, self.run)
        with (
            patch.object(uat, "CAPTURES", self.root),
            patch.object(uat, "source_fingerprint", return_value="current"),
            patch.object(uat, "verify_installed_identity"),
            patch.object(uat, "execute", side_effect=responses or AssertionError("No device command expected")),
        ):
            try:
                return uat.operate(SimpleNamespace(command=command, run=str(run_path), **options))
            finally:
                self.run = uat.load_json(run_path)

    def process_commands(self, log_text, alive=True, clock_delay=0):
        clock_reads = []
        def respond(command, timeout=120):
            if "pidof" in command:
                return (0, "4321\n") if alive else (1, "")
            if command[-1] == "/proc/4321/stat":
                fields = ["S", *(["0"] * 18), "5000"]
                return 0, f"4321 (sample process) {' '.join(fields)}\n"
            if command[-2:] == ["id", "-u"]:
                return 0, "10213\n"
            if command[-2:] == ["getconf", "CLK_TCK"]:
                return 0, "100\n"
            if command[-1] == "/proc/uptime":
                elapsed = 100 + (clock_delay if clock_reads else 0)
                clock_reads.append("uptime")
                return 0, f"{elapsed}.00 200.00\n"
            if command[-2:] == ["date", "+%s.%N"]:
                elapsed = 1050 + (clock_delay if clock_reads else 0)
                clock_reads.append("wall")
                return 0, f"{elapsed}.000000000\n"
            if "logcat" in command:
                return 0, log_text
            raise AssertionError(f"Unexpected process command: {command}")
        return respond

    def logged_verdict(self, text, alive=True, clock_delay=0):
        screenshot = self.run["journeys"][0]["evidence"][0]
        self.run_operation("log", responses=self.process_commands(text, alive, clock_delay), name="owned-process")
        self.run["journeys"][0]["evidence"] = [
            screenshot,
            uat.evidence_record(self.root, self.root / "owned-process.log", reviewed=True),
        ]
        return self.verdict()

    def test_pass_requires_live_journey_and_full_current_build_evidence(self):
        self.assertEqual("PASS", self.verdict()["status"])
        self.run["journeys"][0]["status"] = "PENDING"
        self.assertEqual("BLOCKED", self.verdict()["status"])


    def test_run_verdict_is_scoped_and_never_overall_readiness(self):
        result = self.verdict()
        self.assertEqual("run", result["scope"]["kind"])
        self.assertEqual("app", result["scope"]["flavor"])
        self.assertFalse(result["overallReadiness"])

    def test_missing_plan_binding_blocks_legacy_run(self):
        self.run.pop("planSource")
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_missing_plan_binding_does_not_hide_an_observed_failure(self):
        self.run.pop("planSource")
        self.run["journeys"][0]["status"] = "FAIL"
        self.assertEqual("FAIL", self.verdict()["status"])

    def test_changed_or_missing_current_plan_blocks_run(self):
        self.plan_path.write_text(json.dumps({"requireFullInstrumentation": False}))
        self.assertEqual("BLOCKED", self.verdict()["status"])
        self.plan_path.unlink()
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_wrong_flavor_artifact_and_changed_sources_block_acceptance(self):
        self.run["artifact"]["sha256"] = "github-sha"
        self.assertEqual("BLOCKED", self.verdict()["status"])
        self.run["artifact"]["sha256"] = "app-sha"
        self.run["sourceFingerprint"] = "old-source"
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_missing_changed_or_unreviewed_screenshot_cannot_be_reused(self):
        self.run["journeys"][0]["evidence"][0]["reviewed"] = False
        self.assertEqual("BLOCKED", self.verdict()["status"])
        self.run["journeys"][0]["evidence"][0]["reviewed"] = True
        (self.root / "screen.png").write_bytes(png_bytes() + b"changed")
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_external_evidence_paths_are_rejected(self):
        with tempfile.TemporaryDirectory() as external:
            path = Path(external) / "outside.log"
            path.write_text("not owned by this run")
            with self.assertRaises(ValueError):
                uat.evidence_record(self.root, path, reviewed=True)

    def test_blocker_failure_and_explicit_exclusion_are_distinct_verdicts(self):
        journey = self.run["journeys"][0]
        journey["status"] = "FAIL"
        self.assertEqual("FAIL", self.verdict()["status"])
        journey["status"] = "BLOCKED"
        self.assertEqual("BLOCKED", self.verdict()["status"])
        journey["status"] = "EXCLUDED"
        journey["reason"] = "missing key"
        self.assertEqual("BLOCKED", self.verdict()["status"])
        self.run["plan"]["approvedExclusions"] = [{"journey": "account", "approval": "User explicitly approved this exclusion", "reason": "missing key"}]
        result = self.verdict()
        self.assertEqual("PASS_WITH_APPROVED_EXCLUSIONS", result["status"])
        self.assertEqual(0, result["journeys"]["passed"])
        self.assertEqual(1, result["journeys"]["excluded"])

    def test_targeted_success_does_not_relabel_failed_full_suite(self):
        self.run["instrumentation"] = [
            {"scope": "full", "status": "FAIL", "failed": 1},
            {"scope": "example.JourneyTest", "status": "PASS", "failed": 0},
        ]
        self.assertNotEqual("PASS", self.verdict()["status"])

    def test_unit_build_success_is_not_a_live_uat_substitute(self):
        self.run["instrumentation"] = []
        self.run["journeys"][0]["evidence"] = []
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_selected_journeys_cannot_disappear_from_the_report(self):
        self.run["selectedJourneys"].append("unexecuted")
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_saved_instrumentation_log_is_required_and_must_remain_unchanged(self):
        (self.root / "instrumentation-01.log").write_text("partial output")
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_application_fatal_log_prevents_a_false_live_pass(self):
        (self.root / "app.log").write_text("FATAL EXCEPTION: main")
        self.run["journeys"][0]["evidence"][1] = uat.evidence_record(self.root, self.root / "app.log", reviewed=True)
        self.assertEqual("FAIL", self.verdict()["status"])
        self.assertEqual(0, self.verdict()["journeys"]["passed"])

    def test_fatal_log_still_fails_when_observation_is_blank(self):
        self.run["journeys"][0]["observation"] = " \t\n"
        (self.root / "app.log").write_text("FATAL EXCEPTION: main")
        self.run["journeys"][0]["evidence"][1] = uat.evidence_record(self.root, self.root / "app.log", reviewed=True)
        self.assertEqual("FAIL", self.verdict()["status"])

    def test_blank_or_nontext_observations_cannot_pass(self):
        for observation in ("", " \t\n", None, 0):
            with self.subTest(observation=observation):
                self.run["journeys"][0]["observation"] = observation
                result = self.verdict()
                self.assertEqual("BLOCKED", result["status"])
                self.assertIn("nonblank observation", " ".join(result["reasons"]))

    def test_record_rejects_blank_observation_without_appending_attempt(self):
        self.run["journeys"][0]["status"] = "PENDING"
        self.run["journeys"][0]["evidence"] = []
        for status in ("PASS", "FAIL", "BLOCKED", "EXCLUDED"):
            for observation in ("", " \t\n"):
                with self.subTest(status=status, observation=observation):
                    with self.assertRaisesRegex(ValueError, "observation"):
                        self.run_operation(
                            "record", journey="account", status=status, observation=observation,
                            reason="Recorded reason", evidence=["screen.png", "app.log"], reviewed=True,
                        )
                    self.assertEqual("PENDING", self.run["journeys"][0]["status"])
                    self.assertEqual([], self.run["journeys"][0]["attempts"])

    def test_failed_attempt_stays_failed_even_if_top_level_is_later_pass(self):
        self.run["journeys"][0]["attempts"] = [{"status": "FAIL", "observation": "Account draft disappeared"}]
        self.assertEqual("FAIL", self.verdict()["status"])

    def test_later_targeted_failure_invalidates_an_earlier_full_pass(self):
        path = self.root / "instrumentation-02.log"
        path.write_text(instrumentation_output([-2]))
        self.run["instrumentation"].append({"scope": "example.JourneyTest", "path": path.name, "sha256": uat.digest(path), **uat.parse_instrumentation(path.read_text(), 0, set())})
        self.assertEqual("FAIL", self.verdict()["status"])

    def test_fixture_and_instrumentation_files_are_not_live_checkpoints(self):
        path = self.root / "fixture.png"
        path.write_bytes(png_bytes())
        self.run["journeys"][0]["evidence"] = [uat.evidence_record(self.root, self.root / name, reviewed=True) for name in ("fixture.png", "instrumentation-01.log")]
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_checkpoint_from_another_data_epoch_is_not_reused(self):
        self.run["journeys"][0]["dataEpoch"] = 2
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_one_checkpoint_pair_cannot_accept_a_different_journey(self):
        self.run["selectedJourneys"].append("other")
        self.run["journeys"].append({**self.run["journeys"][0], "id": "other"})
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_record_rejects_another_passing_journeys_checkpoint_before_saving(self):
        self.run["selectedJourneys"].append("profile")
        self.run["journeys"].append({"id": "profile", "status": "PENDING", "attempts": [], "evidence": []})
        with self.assertRaises(ValueError):
            self.run_operation(
                "record", journey="profile", status="PASS", observation="Profile rendered correctly",
                reason=None, evidence=["screen.png", "app.log"], reviewed=True,
            )
        self.assertEqual("PENDING", self.run["journeys"][1]["status"])
        self.assertEqual("BLOCKED", self.verdict()["status"])

    def test_record_can_retain_its_own_reviewed_checkpoint(self):
        self.run_operation(
            "record", journey="account", status="PASS", observation="Complete account draft was discarded",
            reason=None, evidence=["screen.png", "app.log"], reviewed=True,
        )
        self.assertEqual("PASS", self.verdict()["status"])

    def test_recycled_pid_history_cannot_fail_the_current_process(self):
        text = (
            "900.000 4321 4321 E AndroidRuntime: FATAL EXCEPTION: old process\n"
            "1001.000 4321 4321 I AniTrend: current application initialized\n"
        )
        self.assertEqual("PASS", self.logged_verdict(text)["status"])

    def test_current_process_fatal_remains_a_failure(self):
        text = "1001.000 4321 4321 E AndroidRuntime: FATAL EXCEPTION: current process\n"
        self.assertEqual("FAIL", self.logged_verdict(text)["status"])

    def test_same_pid_with_new_start_ticks_does_not_reuse_old_ownership(self):
        self.run["lastProcessIdentity"] = {
            "pid": "4321", "uid": "10213", "startTicks": 1000, "clockTicksPerSecond": 100,
            "notBeforeEpoch": 1, "dataEpoch": 1,
            "clockSampleOrder": "wall-before-uptime",
        }
        text = (
            "900.000 4321 4321 E AndroidRuntime: FATAL EXCEPTION: prior process\n"
            "1001.000 4321 4321 I AniTrend: restarted application initialized\n"
        )
        self.assertEqual("PASS", self.logged_verdict(text)["status"])

    def test_owned_process_fatal_is_preserved_after_exit(self):
        self.run["lastProcessId"] = "4321"
        self.run["lastProcessIdentity"] = {
            "pid": "4321", "uid": "10213", "startTicks": 5000, "clockTicksPerSecond": 100,
            "notBeforeEpoch": 999, "dataEpoch": 1,
            "clockSampleOrder": "wall-before-uptime",
        }
        text = "1001.000 4321 4321 E AndroidRuntime: FATAL EXCEPTION: exited application\n"
        self.assertEqual("FAIL", self.logged_verdict(text, alive=False)["status"])

    def test_unattributed_postmortem_log_cannot_establish_a_current_app_verdict(self):
        self.run["lastProcessId"] = "4321"
        text = "900.000 4321 4321 E AndroidRuntime: FATAL EXCEPTION: unknown process lifetime\n"
        self.assertEqual("BLOCKED", self.logged_verdict(text, alive=False)["status"])

    def test_device_query_delay_cannot_hide_an_early_current_fatal(self):
        text = "1000.500 4321 4321 E AndroidRuntime: FATAL EXCEPTION: early current process\n"
        self.assertEqual("FAIL", self.logged_verdict(text, clock_delay=4)["status"])

    def test_old_cached_clock_bound_is_refreshed_before_accepting_logs(self):
        self.run["lastProcessIdentity"] = {
            "pid": "4321", "uid": "10213", "startTicks": 5000, "clockTicksPerSecond": 100,
            "notBeforeEpoch": 1003, "dataEpoch": 1,
        }
        text = "1000.500 4321 4321 E AndroidRuntime: FATAL EXCEPTION: early current process\n"
        self.assertEqual("FAIL", self.logged_verdict(text)["status"])

    def test_numeric_message_continuation_cannot_hide_a_current_fatal(self):
        text = (
            "1001.000 4321 4321 E AndroidRuntime: application failed\n"
            "0 FATAL EXCEPTION: current process continuation\n"
        )
        self.assertEqual("FAIL", self.logged_verdict(text)["status"])

    def test_unattributable_new_buffer_output_cannot_pass(self):
        text = (
            "900.000 4321 4321 I AniTrend: historical message\n"
            "--------- beginning of crash\n"
            "FATAL EXCEPTION: unknown timestamp\n"
        )
        self.assertEqual("BLOCKED", self.logged_verdict(text)["status"])


class SourceIdentityTest(unittest.TestCase):
    def test_editorconfig_changes_invalidate_prepared_identity(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with patch.object(uat, "ROOT", root):
                uat.require_command(["git", "init", "--quiet"])
                config = root / ".editorconfig"
                config.write_text("root = true\n")
                uat.require_command(["git", "add", "-f", "--", ".editorconfig"])
                original = uat.source_fingerprint()
                config.write_text("root = true\n[*.kt]\nindent_size = 4\n")
                self.assertNotEqual(original, uat.source_fingerprint())

    def test_build_logic_scripts_invalidate_prepared_identity(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with patch.object(uat, "ROOT", root):
                uat.require_command(["git", "init", "--quiet"])
                (root / "buildSrc").mkdir()
                build = root / "buildSrc/build.gradle.kts"
                settings = root / "buildSrc/settings.gradle.kts"
                build.write_text("plugins {}")
                settings.write_text('rootProject.name = "build-logic"')
                uat.require_command(["git", "add", "-f", "--", "buildSrc"])
                original = uat.source_fingerprint()
                build.write_text("plugins { kotlin(`jvm`) }")
                self.assertNotEqual(original, uat.source_fingerprint())
                original = uat.source_fingerprint()
                settings.write_text('rootProject.name = "changed-build-logic"')
                self.assertNotEqual(original, uat.source_fingerprint())

    def test_module_model_and_wrapper_changes_invalidate_identity(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with patch.object(uat, "ROOT", root):
                uat.require_command(["git", "init", "--quiet"])
                model = root / "app/objectbox-models/default.json"
                model.parent.mkdir(parents=True)
                model.write_text('{"modelVersion": 1}')
                wrapper = root / "gradlew"
                wrapper.write_text("#!/bin/sh\n# original")
                uat.require_command(["git", "add", "-f", "--", "app", "gradlew"])
                for path, contents in ((model, '{"modelVersion": 2}'), (wrapper, "#!/bin/sh\n# changed")):
                    original = uat.source_fingerprint()
                    path.write_text(contents)
                    self.assertNotEqual(original, uat.source_fingerprint())

    def test_indexing_an_applied_deletion_keeps_working_tree_identity(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with patch.object(uat, "ROOT", root):
                uat.require_command(["git", "init", "--quiet"])
                source = root / "app/src/Main.kt"
                source.parent.mkdir(parents=True)
                source.write_text("class Main")
                uat.require_command(["git", "add", "-f", "--", "app"])
                original = uat.source_fingerprint()
                source.unlink()
                deleted = uat.source_fingerprint()
                self.assertNotEqual(original, deleted)
                uat.require_command(["git", "rm", "--cached", "-f", "--quiet", "--", "app/src/Main.kt"])
                self.assertEqual(deleted, uat.source_fingerprint())




class CrashEvidenceTest(unittest.TestCase):
    def test_last_owned_pid_preserves_log_after_process_exit(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            run_path = root / "run.json"
            build_path = root / "build.json"
            uat.save_json(build_path, {})
            uat.save_json(run_path, {"sourceFingerprint": "current", "buildRecord": str(build_path), "serial": "emulator-5554", "artifact": {"sha256": "app-sha"}, "plan": {"packageName": "com.mxt.anitrend"}, "lastProcessId": "4321", "dataEpoch": 1, "checkpoints": []})
            args = SimpleNamespace(command="log", run=str(run_path), name="crash")
            with patch.object(uat, "CAPTURES", root), patch.object(uat, "source_fingerprint", return_value="current"), patch.object(uat, "verify_installed_identity"), patch.object(uat, "execute", side_effect=[(1, ""), (0, "FATAL EXCEPTION: main\\nProcess: com.mxt.anitrend\\n")]):
                self.assertEqual(0, uat.operate(args))
            self.assertIn("FATAL EXCEPTION", (root / "crash.log").read_text())
            self.assertEqual("4321", json.loads(run_path.read_text())["lastProcessId"])


class LegacyRunDiagnosticsTest(unittest.TestCase):
    def test_capture_and_record_remain_available_without_plan_binding(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            captures = root / "captures"
            run_root = captures / "uat" / "legacy"
            run_root.mkdir(parents=True)
            build_path = run_root / "build.json"
            run_path = run_root / "run.json"
            uat.save_json(build_path, {})
            uat.save_json(run_path, {
                "sourceFingerprint": "current",
                "buildRecord": str(build_path),
                "serial": "historical-device",
                "plan": {"packageName": "com.mxt.anitrend"},
                "selectedJourneys": ["legacy-journey"],
                "journeys": [{"id": "legacy-journey", "status": "PENDING", "attempts": [], "evidence": []}],
                "dataEpoch": 1,
                "checkpoints": [],
            })

            def capture_png(command, **options):
                options["stdout"].write(png_bytes())
                return SimpleNamespace(returncode=0, stderr=b"")

            with (
                patch.object(uat, "CAPTURES", captures),
                patch.object(uat, "source_fingerprint", return_value="current"),
                patch.object(uat, "verify_installed_identity"),
                patch.object(uat.subprocess, "run", side_effect=capture_png),
                patch.object(uat, "execute", return_value=(1, "")),
                patch("builtins.print"),
            ):
                self.assertEqual(0, uat.operate(SimpleNamespace(command="capture", run=str(run_path), name="historical")))
                self.assertEqual(0, uat.operate(SimpleNamespace(
                    command="record",
                    run=str(run_path),
                    journey="legacy-journey",
                    status="FAIL",
                    observation="Observed failure",
                    reason=None,
                    evidence=None,
                    reviewed=False,
                )))
            recorded = json.loads(run_path.read_text())
            self.assertNotIn("planSource", recorded)
            self.assertEqual("FAIL", recorded["journeys"][0]["attempts"][0]["status"])


class CaptureTransactionTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.base = Path(self.directory.name)
        self.captures = self.base / "captures"
        self.root = self.captures / "uat" / "run"
        self.root.mkdir(parents=True)
        self.bin = self.base / "bin"
        self.bin.mkdir()
        self.adb = self.bin / "adb"
        self.build_path = self.root / "build.json"
        self.run_path = self.root / "run.json"
        plan = {"packageName": "com.mxt.anitrend", "requireFullInstrumentation": True}
        plan_path = self.root / "plan.json"
        uat.save_json(plan_path, plan)
        build = {"sourceFingerprint": "current", "checks": {"status": "PASS"}, "flavors": {"app": {"apkSha256": "app-sha"}}}
        uat.save_json(self.build_path, build)
        instrument_log = self.root / "instrumentation.log"
        instrument_output = instrumentation_output([0])
        instrument_log.write_text(instrument_output)
        instrument = {
            "scope": "full", "path": instrument_log.name, "sha256": uat.digest(instrument_log),
            **uat.parse_instrumentation(instrument_output, 0, set()),
        }
        log = self.root / "screen.log"
        log.write_text("Observed application log\n")
        checkpoint = {**uat.evidence_record(self.root, log), "producer": "log", "dataEpoch": 1}
        uat.save_json(self.run_path, {
            "sourceFingerprint": "current",
            "buildRecord": str(self.build_path),
            "serial": "fake-device",
            "flavor": "app",
            "artifact": {"sha256": "app-sha"},
            "plan": plan,
            "planSource": {"path": str(plan_path.resolve()), "sha256": uat.digest(plan_path)},
            "selectedJourneys": ["journey"],
            "journeys": [{"id": "journey", "status": "PENDING", "attempts": [], "evidence": []}],
            "dataEpoch": 1,
            "checkpoints": [checkpoint],
            "instrumentation": [instrument],
        })
        self.run_path.chmod(0o600)
        self.original = self.run_path.read_bytes()

    def fake_adb(self, body):
        self.adb.write_text(
            "#!/usr/bin/env python3\n"
            "import sys\n"
            "if sys.argv[1:] != ['-s', 'fake-device', 'exec-out', 'screencap', '-p']:\n"
            "    sys.exit(9)\n"
            + body + "\n"
        )
        self.adb.chmod(0o700)

    def capture(self, name="screen", verify=None):
        with (
            patch.object(uat, "CAPTURES", self.captures),
            patch.object(uat, "source_fingerprint", return_value="current"),
            patch.object(uat, "verify_installed_identity", side_effect=verify),
            patch.object(uat, "live_process_id", return_value=None),
            patch.dict(os.environ, {"PATH": str(self.bin) + os.pathsep + os.environ["PATH"]}),
            patch("builtins.print"),
        ):
            return uat.operate(SimpleNamespace(command="capture", run=str(self.run_path), name=name))

    def assert_failed_capture_preserved_run(self):
        self.assertEqual(self.original, self.run_path.read_bytes())
        self.assertFalse((self.root / "screen.png").exists())
        self.assertFalse(list(self.root.glob(".uat-capture-*")))
        self.assertFalse(list(self.root.glob(".uat-run-*")))

    def test_binary_capture_is_registered_and_accepted_as_reviewed_evidence(self):
        image = png_bytes()
        self.fake_adb(f"sys.stdout.buffer.write({image!r})")
        self.assertEqual(0, self.capture())
        self.assertEqual(image, (self.root / "screen.png").read_bytes())
        run = uat.load_json(self.run_path)
        screenshot = next(item for item in run["checkpoints"] if item["path"] == "screen.png")
        self.assertEqual(("capture", "adb-exec-out-screencap", 1, 1, 1), (
            screenshot["producer"], screenshot["captureBackend"], screenshot["dataEpoch"],
            screenshot["width"], screenshot["height"],
        ))
        self.assertEqual(uat.digest(Path(uat.__file__)), screenshot["runnerSha256"])
        self.assertEqual(0o600, self.run_path.stat().st_mode & 0o777)
        with (
            patch.object(uat, "CAPTURES", self.captures),
            patch.object(uat, "source_fingerprint", return_value="current"),
            patch("builtins.print"),
        ):
            self.assertEqual(0, uat.operate(SimpleNamespace(
                command="record", run=str(self.run_path), journey="journey", status="PASS",
                observation="The screenshot and log were reviewed.", reason=None,
                evidence=["screen.png", "screen.log"], reviewed=True,
            )))
        run = uat.load_json(self.run_path)
        self.assertEqual("PASS", run["journeys"][0]["status"])
        self.assertEqual("PASS", uat.acceptance_verdict(run, uat.load_json(self.build_path), "current", self.root)["status"])

    def test_failed_or_incomplete_adb_output_leaves_no_checkpoint_or_partial_file(self):
        for body in (
            "sys.stdout.buffer.write(b'partial'); sys.stderr.write('Authorization: Bearer test-secret'); sys.exit(7)",
            "sys.stdout.buffer.write(b'not a complete PNG')",
        ):
            with self.subTest(body=body):
                self.fake_adb(body)
                with self.assertRaises((RuntimeError, ValueError)) as raised:
                    self.capture()
                self.assertNotIn("test-secret", str(raised.exception))
                self.assert_failed_capture_preserved_run()

    def test_timed_out_capture_leaves_no_checkpoint_or_partial_file(self):
        def timeout(command, **options):
            options["stdout"].write(b"partial")
            raise uat.subprocess.TimeoutExpired(command, 120)

        with patch.object(uat.subprocess, "run", side_effect=timeout):
            with self.assertRaisesRegex(RuntimeError, "timed out"):
                self.capture()
        self.assert_failed_capture_preserved_run()

    def test_historical_checkpoint_name_cannot_be_reused_after_file_loss(self):
        self.fake_adb(f"sys.stdout.buffer.write({png_bytes()!r})")
        self.capture()
        previous = self.run_path.read_bytes()
        (self.root / "screen.png").unlink()
        with self.assertRaisesRegex(ValueError, "append-only"):
            self.capture()
        self.assertEqual(previous, self.run_path.read_bytes())
        self.assertFalse((self.root / "screen.png").exists())

    def test_dangling_symlink_collision_preserves_existing_link_and_run(self):
        self.fake_adb(f"sys.stdout.buffer.write({png_bytes()!r})")
        target = self.root / "screen.png"
        target.symlink_to("missing.png")
        with self.assertRaisesRegex(ValueError, "append-only"):
            self.capture()
        self.assertTrue(target.is_symlink())
        self.assertEqual(Path("missing.png"), target.readlink())
        self.assertEqual(self.original, self.run_path.read_bytes())

    def test_manifest_write_failure_preserves_prior_run_and_removes_new_capture(self):
        self.fake_adb(f"sys.stdout.buffer.write({png_bytes()!r})")

        def fail_manifest(path, value):
            Path(path).write_text("{")
            raise OSError("simulated manifest failure")

        with patch.object(uat, "save_json", side_effect=fail_manifest):
            with self.assertRaisesRegex(OSError, "manifest failure"):
                self.capture()
        self.assert_failed_capture_preserved_run()

    def test_concurrent_destination_creation_preserves_existing_bytes(self):
        target = self.root / "screen.png"
        self.fake_adb(
            f"from pathlib import Path; Path({str(target)!r}).write_bytes(b'other evidence'); "
            f"sys.stdout.buffer.write({png_bytes()!r})"
        )
        with self.assertRaises(FileExistsError):
            self.capture()
        self.assertEqual(b"other evidence", target.read_bytes())
        self.assertEqual(self.original, self.run_path.read_bytes())
        self.assertFalse(list(self.root.glob(".uat-capture-*")))
        self.assertFalse(list(self.root.glob(".uat-run-*")))

    def test_runner_change_during_preflight_does_not_publish_evidence(self):
        self.fake_adb(f"sys.stdout.buffer.write({png_bytes()!r})")
        original_digest = uat.digest
        runner_path = Path(uat.__file__).resolve()
        changed = False

        def verify_then_change(_run):
            nonlocal changed
            changed = True

        def changing_digest(path):
            if Path(path).resolve() == runner_path:
                return "changed" if changed else uat.RUNNER_SHA256
            return original_digest(path)

        with patch.object(uat, "digest", side_effect=changing_digest):
            with self.assertRaisesRegex(RuntimeError, "runner changed"):
                self.capture(verify=verify_then_change)
        self.assertTrue(changed)
        self.assert_failed_capture_preserved_run()

    def test_interruption_after_manifest_replace_preserves_registered_screenshot(self):
        image = png_bytes()
        self.fake_adb(f"sys.stdout.buffer.write({image!r})")
        replace = uat.os.replace

        def replace_then_interrupt(source, destination):
            replace(source, destination)
            raise KeyboardInterrupt()

        with patch.object(uat.os, "replace", side_effect=replace_then_interrupt):
            with self.assertRaises(KeyboardInterrupt):
                self.capture()
        self.assertEqual(image, (self.root / "screen.png").read_bytes())
        run = uat.load_json(self.run_path)
        screenshot = next(item for item in run["checkpoints"] if item["path"] == "screen.png")
        self.assertEqual(uat.digest(self.root / "screen.png"), screenshot["sha256"])
        self.assertFalse(list(self.root.glob(".uat-capture-*")))
        self.assertFalse(list(self.root.glob(".uat-run-*")))


class DeviceOwnershipTest(unittest.TestCase):
    def test_installed_byte_identity_detects_other_build_with_same_version(self):
        run = {"artifact": {"sha256": "expected", "versionName": "1.13.1"}, "plan": {"packageName": "com.mxt.anitrend"}}
        with patch.object(uat, "adb", side_effect=["versionName=1.13.1", "package:/data/app/base.apk", "wrong /data/app/base.apk"]):
            with self.assertRaises(RuntimeError):
                uat.verify_installed_identity(run)

    def test_device_lease_rejects_a_second_owner_without_waiting(self):
        with tempfile.TemporaryDirectory() as directory:
            with patch.object(uat, "CAPTURES", Path(directory)):
                with uat.device_lease("emulator-5554"):
                    with self.assertRaises(RuntimeError):
                        with uat.device_lease("emulator-5554"):
                            self.fail("A second owner must not enter")


class SensitiveEvidenceTest(unittest.TestCase):
    def test_credentials_are_redacted_without_hiding_service_failure(self):
        original = 'Authorization: Bearer test-secret\nhttps://example.test/path?api_key=private&code=oauth-code\n{"access_token":"token-value"}\nHTTP 401'
        sanitized = uat.sanitize_text(original)
        for value in ("test-secret", "private", "oauth-code", "token-value"):
            self.assertNotIn(value, sanitized)
        self.assertIn("HTTP 401", sanitized)
        self.assertIn("REDACTED", sanitized)

    def test_unquoted_token_and_nested_quoted_value_are_not_persisted(self):
        original = 'access_token: raw-access, refresh_token: raw-refresh, id_token=raw-id, client_secret: "quoted-secret"'
        sanitized = uat.sanitize_text(original)
        for value in ("raw-access", "raw-refresh", "raw-id", "quoted-secret"):
            self.assertNotIn(value, sanitized)
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "record.json"
            uat.save_json(path, {"observation": original})
            for value in ("raw-access", "raw-refresh", "raw-id", "quoted-secret"):
                self.assertNotIn(value, path.read_text())


class StartPlanBindingTest(unittest.TestCase):
    def start_run(self, custom, excluded=False):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        root = Path(temporary.name)
        captures = root / "captures"
        output = captures / "uat" / "plan-binding"
        output.mkdir(parents=True)
        default_plan = root / "catalog.json"
        custom_plan = root / "custom-catalog.json"
        plan_path = custom_plan if custom else default_plan
        plan = {
            "schemaVersion": 1,
            "packageName": "com.mxt.anitrend",
            "instrumentationRunner": "com.mxt.anitrend.test/androidx.test.runner.AndroidJUnitRunner",
            "requireFullInstrumentation": True,
            "approvedExclusions": [],
            "journeys": [{"id": "account", "flavors": ["app"]}],
        }
        plan_path.write_text(json.dumps(plan))
        original_plan = plan_path.read_bytes()
        apk = root / "app.apk"
        test_apk = root / "test.apk"
        apk.write_bytes(b"app apk")
        test_apk.write_bytes(b"test apk")
        build_path = output / "build.json"
        metadata = {"packageName": "com.mxt.anitrend", "versionCode": "1", "versionName": "1.0"}
        build = {
            "sourceFingerprint": "current",
            "checks": {"status": "PASS"},
            "flavors": {
                "app": {
                    "apk": str(apk),
                    "testApk": str(test_apk),
                    "apkSha256": uat.digest(apk),
                    "testApkSha256": uat.digest(test_apk),
                    "metadata": metadata,
                },
            },
        }
        uat.save_json(build_path, build)

        def fake_adb(run, *arguments, timeout=120):
            if arguments[:3] == ("shell", "dumpsys", "package"):
                return "versionName=1.0"
            if arguments[:3] == ("shell", "getprop", "ro.build.version.sdk"):
                return "36"
            if arguments[:3] == ("shell", "pm", "path"):
                return "package:/data/app/com.mxt.anitrend/base.apk"
            if arguments[:2] == ("shell", "sha256sum"):
                return f"{uat.digest(apk)}  /data/app/com.mxt.anitrend/base.apk"
            if arguments == ("get-state",):
                return "device"
            if arguments[:3] == ("shell", "pm", "clear"):
                return "Success"
            if arguments[:4] == ("shell", "cmd", "package", "resolve-activity"):
                return "com.mxt.anitrend/.MainActivity\n"
            return ""

        argv = [
            "uat.py", "start", "--build-record", str(build_path),
            "--flavor", "app", "--serial", "test-device", "--name", "app-run",
        ]
        if custom:
            argv.extend(["--plan", str(custom_plan)])
        if excluded:
            argv.extend(["--exclude", "account", "--approval", "current approval", "--exclusion-reason", "out of scope"])
        with (
            patch.object(uat, "ROOT", root),
            patch.object(uat, "CAPTURES", captures),
            patch.object(uat, "PLAN", default_plan),
            patch.object(uat, "source_fingerprint", return_value="current"),
            patch.object(uat, "device_lease", return_value=nullcontext()),
            patch.object(uat, "adb", side_effect=fake_adb),
            patch.object(uat, "execute", return_value=(1, "")),
            patch("sys.argv", argv),
            patch("builtins.print"),
        ):
            self.assertEqual(0, uat.main())
        run_path = output / "app-run" / "run.json"
        return json.loads(run_path.read_text()), plan_path, original_plan

    def test_default_plan_is_bound_by_canonical_path_and_digest(self):
        run, plan_path, original = self.start_run(custom=False)
        self.assertEqual(
            {"path": str(plan_path.resolve()), "sha256": uat.digest(plan_path)},
            run["planSource"],
        )
        self.assertEqual(original, plan_path.read_bytes())

    def test_custom_plan_and_exclusion_approval_remain_run_specific(self):
        run, plan_path, original = self.start_run(custom=True, excluded=True)
        self.assertEqual(
            {"path": str(plan_path.resolve()), "sha256": uat.digest(plan_path)},
            run["planSource"],
        )
        self.assertEqual(original, plan_path.read_bytes())
        self.assertEqual(
            [{"journey": "account", "approval": "current approval", "reason": "out of scope"}],
            run["plan"]["approvedExclusions"],
        )


class FinalizationGateTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        self.captures = self.root / "captures"
        self.output = self.captures / "uat" / "aggregate"
        self.output.mkdir(parents=True)
        self.plan_path = self.root / "journeys.json"
        self.plan = {
            "schemaVersion": 1,
            "packageName": "com.mxt.anitrend",
            "instrumentationRunner": "com.mxt.anitrend.test/androidx.test.runner.AndroidJUnitRunner",
            "requireFullInstrumentation": True,
            "allowedInstrumentationSkips": {"app": [], "github": []},
            "approvedExclusions": [],
            "journeys": [
                {"id": "shared", "flavors": ["app", "github"]},
                {"id": "app-only", "flavors": ["app"]},
                {"id": "github-only", "flavors": ["github"]},
            ],
        }
        self.plan_path.write_text(json.dumps(self.plan))
        self.build_path = self.output / "build.json"
        self.build = {
            "sourceFingerprint": "current",
            "checks": {"status": "PASS"},
            "flavors": {
                "app": {"apkSha256": "app-apk"},
                "github": {"apkSha256": "github-apk"},
            },
        }
        uat.save_json(self.build_path, self.build)

    def make_run(self, flavor, selected, directory_name=None):
        run_root = self.output / (directory_name or flavor)
        run_root.mkdir()
        data_epoch = 1
        checkpoints, journeys = [], []
        catalog = {item["id"]: item for item in self.plan["journeys"]}
        for journey_id in selected:
            screenshot = run_root / f"{journey_id}.png"
            app_log = run_root / f"{journey_id}.log"
            screenshot.write_bytes(png_bytes())
            app_log.write_text("Observed application log\n")
            evidence = [
                uat.evidence_record(run_root, screenshot, reviewed=True),
                uat.evidence_record(run_root, app_log, reviewed=True),
            ]
            checkpoints.extend([
                {**evidence[0], "producer": "capture", "dataEpoch": data_epoch},
                {**evidence[1], "producer": "log", "dataEpoch": data_epoch},
            ])
            journeys.append({
                **catalog[journey_id],
                "status": "PASS",
                "observation": f"{journey_id} completed",
                "reason": None,
                "dataEpoch": data_epoch,
                "evidence": evidence,
                "attempts": [],
            })
        instrumentation_path = run_root / "instrumentation-01.log"
        instrumentation_path.write_text(instrumentation_output([0]))
        instrumentation = {
            "scope": "full",
            "path": instrumentation_path.name,
            "sha256": uat.digest(instrumentation_path),
            **uat.parse_instrumentation(instrumentation_path.read_text(), 0, set()),
        }
        run = {
            "schemaVersion": 1,
            "flavor": flavor,
            "serial": f"{flavor}-device",
            "sourceFingerprint": "current",
            "buildRecord": str(self.build_path.resolve()),
            "artifact": {"sha256": self.build["flavors"][flavor]["apkSha256"]},
            "planSource": {"path": str(self.plan_path.resolve()), "sha256": uat.digest(self.plan_path)},
            "selectedJourneys": list(selected),
            "plan": {**self.plan, "approvedExclusions": []},
            "dataEpoch": data_epoch,
            "checkpoints": checkpoints,
            "journeys": journeys,
            "instrumentation": [instrumentation],
        }
        run_path = run_root / "run.json"
        uat.save_json(run_path, run)
        return run_path

    def make_complete_pair(self, suffix=""):
        app = self.make_run("app", ["shared", "app-only"], f"app{suffix}")
        github = self.make_run("github", ["shared", "github-only"], f"github{suffix}")
        return app, github

    def verdict(self, run_paths):
        with (
            patch.object(uat, "CAPTURES", self.captures),
            patch.object(uat, "source_fingerprint", return_value="current"),
        ):
            return uat.overall_verdict(self.build_path, run_paths, self.plan_path)

    def test_app_subset_and_missing_github_do_not_finalize(self):
        app = self.make_run("app", ["shared"], "app-subset")
        result = self.verdict([app])
        self.assertEqual("BLOCKED", result["status"])
        self.assertIn("app-only", " ".join(result["reasons"]))
        self.assertIn("github", " ".join(result["reasons"]))

    def test_duplicate_flavors_are_rejected(self):
        app, _ = self.make_complete_pair("-duplicate")
        result = self.verdict([app, app])
        self.assertEqual("BLOCKED", result["status"])
        self.assertIn("duplicate", " ".join(result["reasons"]).lower())

    def test_current_complete_app_and_github_runs_finalize(self):
        result = self.verdict(self.make_complete_pair("-complete"))
        self.assertEqual("PASS", result["status"])
        self.assertEqual(["app", "github"], sorted(result["flavors"]))
        self.assertEqual("overall", result["scope"]["kind"])

    def test_build_source_plan_and_apk_mismatches_block_finalization(self):
        app, github = self.make_complete_pair("-mismatch")
        original = json.loads(app.read_text())
        for name, update in (
            ("build", lambda run: run.update(buildRecord=str(self.root / "other-build.json"))),
            ("source", lambda run: run.update(sourceFingerprint="stale")),
            ("plan", lambda run: run["planSource"].update(sha256="wrong-plan")),
            ("apk", lambda run: run["artifact"].update(sha256="wrong-apk")),
        ):
            with self.subTest(identity=name):
                changed = json.loads(json.dumps(original))
                update(changed)
                uat.save_json(app, changed)
                result = self.verdict([app, github])
                self.assertEqual("BLOCKED", result["status"])
        uat.save_json(app, original)

    def test_approved_exclusion_is_honest_in_overall_status(self):
        app, github = self.make_complete_pair("-exclusion")
        run = json.loads(app.read_text())
        journey = next(item for item in run["journeys"] if item["id"] == "app-only")
        journey.update(status="EXCLUDED", reason="service unavailable", evidence=[])
        run["plan"]["approvedExclusions"] = [{
            "journey": "app-only",
            "approval": "current user approval",
            "reason": "service unavailable",
        }]
        uat.save_json(app, run)
        result = self.verdict([app, github])
        self.assertEqual("PASS_WITH_APPROVED_EXCLUSIONS", result["status"])
        self.assertEqual("PASS_WITH_APPROVED_EXCLUSIONS", result["flavors"]["app"]["status"])

    def test_sticky_run_failure_propagates_to_overall_verdict(self):
        app, github = self.make_complete_pair("-sticky")
        run = json.loads(app.read_text())
        journey = next(item for item in run["journeys"] if item["id"] == "shared")
        journey["attempts"] = [{"status": "FAIL", "observation": "Observed regression"}]
        uat.save_json(app, run)
        self.assertEqual("FAIL", self.verdict([app, github])["status"])



if __name__ == "__main__":
    unittest.main()
