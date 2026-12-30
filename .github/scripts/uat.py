#!/usr/bin/env python3
"""Build-bound Android UAT evidence, device isolation, and acceptance verdicts."""

import argparse
import fcntl
from contextlib import contextmanager
import hashlib
import json
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
from uuid import uuid4
from datetime import datetime, timezone
from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[2]
CAPTURES = ROOT / "captures"
PLAN = ROOT / "docs/uat/journeys.json"
FLAVORS = ("app", "github")
PROCESS_CLOCK_ORDER = "wall-before-uptime"


SECRET_NAMES = ("access_token", "refresh_token", "id_token", "password", "client_secret", "api_key", "giphy_key", "code")
SECRET_PATTERN = "|".join(name.replace("_", "[_-]?") for name in SECRET_NAMES)
SECRET_KEYS = {name.replace("_", "") for name in SECRET_NAMES} | {"authorization", "cookie", "setcookie"}


def sanitize_text(text):
    text = re.sub(r"(?im)\b(authorization|cookie|set-cookie)\s*:[^\r\n]*", r"\1: [REDACTED]", text)
    text = re.sub(rf"(?i)([?#&](?:{SECRET_PATTERN})=)[^&#\s\"']+", r"\1[REDACTED]", text)
    text = re.sub(rf'(?i)("(?:{SECRET_PATTERN})"\s*:\s*)"[^"\r\n]*"', r'\1"[REDACTED]"', text)
    return re.sub(rf"""(?i)(\b(?:{SECRET_PATTERN})\s*[:=]\s*)(["']?)[^"'\s,;&#}})]+\2""", r"\1[REDACTED]", text)


def sanitize_value(value):
    if isinstance(value, dict):
        return {
            key: "[REDACTED]" if isinstance(item, str) and str(key).replace("_", "").replace("-", "").lower() in SECRET_KEYS else sanitize_value(item)
            for key, item in value.items()
        }
    if isinstance(value, list):
        return [sanitize_value(item) for item in value]
    return sanitize_text(value) if isinstance(value, str) else value


def digest(path):
    with Path(path).open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


RUNNER_SHA256 = digest(Path(__file__))


def execute(argv, timeout=120):
    try:
        result = subprocess.run(argv, cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout, check=False)
        return result.returncode, result.stdout
    except subprocess.TimeoutExpired as error:
        output = error.stdout or b""
        return 124, output.decode(errors="replace") if isinstance(output, bytes) else output


def require_command(argv, timeout=120):
    code, output = execute(argv, timeout)
    if code:
        raise RuntimeError(f"Command failed ({code}): {argv[0]}\n{sanitize_text(output[-2000:])}")
    return output


def save_json(path, value):
    path = Path(path)
    path.write_text(json.dumps(sanitize_value(value), indent=2, ensure_ascii=False) + "\n")


def load_json(path):
    value = json.loads(Path(path).read_text())
    if not isinstance(value, dict):
        raise ValueError(f"Expected a JSON object: {path}")
    return value

def load_acceptance_plan(path):
    path = Path(path).resolve(strict=True)
    contents = path.read_bytes()
    plan = json.loads(contents)
    if not isinstance(plan, dict):
        raise ValueError(f"Expected an acceptance-plan JSON object: {path}")
    return path, plan, hashlib.sha256(contents).hexdigest()


def plan_source_blockers(run):
    source = run.get("planSource")
    if not isinstance(source, dict) or not isinstance(source.get("path"), str) or not isinstance(source.get("sha256"), str):
        return ["Run metadata is missing its acceptance-plan path and hash binding"]
    try:
        path, current_plan, current_hash = load_acceptance_plan(source["path"])
    except (OSError, ValueError):
        return ["The acceptance plan bound to this run is missing or invalid"]
    blocked = []
    if str(path) != source["path"]:
        blocked.append("The acceptance-plan path is not canonical")
    if current_hash != source["sha256"]:
        blocked.append("The acceptance plan changed after this run started")
    snapshot = run.get("plan")
    if not isinstance(snapshot, dict):
        blocked.append("The run has no acceptance-plan snapshot")
    else:
        current_policy = {key: value for key, value in current_plan.items() if key != "approvedExclusions"}
        snapshot_policy = {key: value for key, value in snapshot.items() if key != "approvedExclusions"}
        if current_policy != snapshot_policy:
            blocked.append("The run's acceptance-plan snapshot does not match its bound plan")
    return blocked




def source_fingerprint():
    paths = ["app", "buildSrc", "gradle", "build.gradle.kts", "settings.gradle.kts", "gradle.properties", ".java-version", ".editorconfig", "gradlew"]
    output = require_command(["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", *paths])
    names = set(output.split("\0")) - {""}
    secrets = ROOT / "app/.config/secrets.properties"
    if secrets.is_file():
        names.add("app/.config/secrets.properties")
    checksum = hashlib.sha256()
    for name in sorted(names):
        path = ROOT / name
        if not path.is_file():
            continue
        checksum.update(name.encode() + b"\0")
        checksum.update(path.read_bytes())
        checksum.update(b"\0")
    return checksum.hexdigest()


def owned_directory(path):
    path = Path(path).resolve()
    if not path.is_relative_to(CAPTURES.resolve()):
        raise ValueError("UAT evidence must stay inside this project's ignored captures directory")
    return path


def evidence_record(root, path, reviewed=False):
    root, path = Path(root).resolve(), Path(path).resolve()
    if not path.is_relative_to(root) or not path.is_file():
        raise ValueError("Evidence must be an existing file owned by this run")
    kind = "screenshot" if path.suffix.lower() == ".png" else "log" if path.suffix.lower() == ".log" else "attachment"
    record = {"path": str(path.relative_to(root)), "sha256": digest(path), "kind": kind, "reviewed": reviewed}
    if kind == "screenshot":
        data = path.read_bytes()
        if len(data) < 45 or data[:8] != b"\x89PNG\r\n\x1a\n" or data[12:16] != b"IHDR" or b"IEND" not in data[-12:]:
            raise ValueError("Screenshot is not a complete PNG")
        record["width"], record["height"] = struct.unpack(">II", data[16:24])
        if not record["width"] or not record["height"]:
            raise ValueError("Screenshot has no visible dimensions")
    return record


def register_checkpoint(run, root, path, producer, **details):
    checkpoint = {
        **evidence_record(root, path),
        "producer": producer,
        "dataEpoch": run["dataEpoch"],
        "recordedAt": datetime.now(timezone.utc).isoformat(),
        **details,
    }
    run.setdefault("checkpoints", []).append(checkpoint)
    return checkpoint


def remember_process_identity(run, pid):
    package = run["plan"]["packageName"]
    stat = adb(run, "exec-out", "run-as", package, "cat", f"/proc/{pid}/stat")
    if stat.split(" ", 1)[0] != pid:
        raise ValueError("Process identity changed while reading its lifetime")
    start_ticks = int(stat.rsplit(")", 1)[1].split()[19])
    previous = run.get("lastProcessIdentity", {})
    if (
        previous.get("pid") == pid and previous.get("startTicks") == start_ticks
        and previous.get("dataEpoch") == run["dataEpoch"]
        and previous.get("clockSampleOrder") == PROCESS_CLOCK_ORDER
    ):
        return
    uid = adb(run, "exec-out", "run-as", package, "id", "-u").strip()
    clock_ticks = int(adb(run, "shell", "getconf", "CLK_TCK").strip())
    # Sample wall time first: inter-command latency can only widen the lookback.
    wall_clock = float(adb(run, "shell", "date", "+%s.%N").strip())
    uptime = float(adb(run, "shell", "cat", "/proc/uptime").split()[0])
    if not uid.isdecimal() or clock_ticks <= 0 or not (0 <= start_ticks / clock_ticks <= uptime < wall_clock):
        raise ValueError("Device did not provide a valid owned process lifetime")
    run["lastProcessIdentity"] = {
        "pid": pid,
        "uid": uid,
        "startTicks": start_ticks,
        "clockTicksPerSecond": clock_ticks,
        "dataEpoch": run["dataEpoch"],
        "clockSampleOrder": PROCESS_CLOCK_ORDER,
        # Round toward older entries so startup-time precision cannot hide a fatal.
        "notBeforeEpoch": int(wall_clock - uptime + start_ticks / clock_ticks) - 1,
    }


def live_process_id(run):
    code, output = execute(["adb", "-s", run["serial"], "shell", "pidof", "-s", run["plan"]["packageName"]])
    pid = output.strip()
    if code == 0 and pid.isdecimal():
        run["lastProcessId"] = pid
        try:
            remember_process_identity(run, pid)
        except (OSError, ValueError, IndexError, RuntimeError) as error:
            run.pop("lastProcessIdentity", None)
            run["processIdentityError"] = sanitize_text(str(error))
        else:
            run.pop("processIdentityError", None)
        return pid
    return None


def process_log_output(text, not_before):
    lines, owned_entry = [], False
    timestamp_seen = False
    for line in text.splitlines():
        match = re.match(r"^\s*(\d+\.\d+)\s+\d+\s+\d+\s+\S\s", line)
        if match:
            timestamp_seen = True
            owned_entry = float(match[1]) >= not_before
        elif line.lstrip().startswith("---------"):
            owned_entry = False
            timestamp_seen = False
        elif line.strip() and not timestamp_seen:
            raise ValueError("Logcat output has no attributable epoch timestamp")
        if owned_entry:
            lines.append(line)
    return "\n".join(lines) + ("\n" if lines else "")


def parse_instrumentation(text, exit_code, allowed_skips):
    fields, cases, declared = {}, [], 0
    for line in text.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key, separator, value = line[len("INSTRUMENTATION_STATUS: "):].partition("=")
            if separator:
                fields[key] = value
                if key == "numtests":
                    declared = max(declared, int(value))
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            code = int(line.rsplit(":", 1)[1])
            if code != 1 and fields.get("class") and fields.get("test"):
                cases.append({"class": fields["class"], "test": fields["test"], "code": code, "error": fields.get("stack")})
            fields = {}
    failed = sum(case["code"] not in (0, -3, -4) for case in cases)
    skipped = sum(case["code"] in (-3, -4) for case in cases)
    unapproved = [f"{case['class']}.{case['test']}" for case in cases if case["code"] in (-3, -4) and f"{case['class']}.{case['test']}" not in allowed_skips]
    summary = re.search(r"OK \((\d+) tests?\)", text)
    complete = declared > 0 and len(cases) == declared and summary is not None and int(summary[1]) == declared and "INSTRUMENTATION_CODE: -1" in text
    if failed or "FAILURES!!!" in text:
        status = "FAIL"
    elif exit_code != 0 or not complete or unapproved:
        status = "BLOCKED"
    else:
        status = "PASS"
    return {"status": status, "declared": declared, "tests": len(cases), "passed": len(cases) - failed - skipped, "failed": failed, "skipped": skipped, "unapprovedSkips": unapproved, "complete": complete, "exitCode": exit_code, "cases": cases}


def checkpoint_matches(actual, checkpoint, reference, data_epoch):
    producer = {"screenshot": "capture", "log": "log"}.get(actual["kind"])
    return (
        bool(checkpoint) and producer is not None
        and checkpoint.get("producer") == producer and checkpoint.get("dataEpoch") == data_epoch
        and checkpoint.get("sha256") == actual["sha256"] == reference.get("sha256")
        and reference.get("reviewed") is True
    )


def acceptance_verdict(run, build, current_source, root):
    plan_blockers = plan_source_blockers(run)
    blocked, failures = list(plan_blockers), []
    if run.get("sourceFingerprint") != current_source or build.get("sourceFingerprint") != current_source:
        blocked.append("Source/configuration changed after this build or run")
    flavor = run.get("flavor")
    artifact = run.get("artifact", {}).get("sha256")
    expected = build.get("flavors", {}).get(flavor, {}).get("apkSha256")
    if flavor not in FLAVORS or not artifact or artifact != expected:
        blocked.append("Flavor/APK identity does not match the build record")
    if build.get("checks", {}).get("status") != "PASS":
        blocked.append("Build/unit/format checks have not passed")
    plan = run.get("plan", {})
    approvals = {item["journey"]: item for item in plan.get("approvedExclusions", []) if item.get("approval") and item.get("reason")}
    checkpoints = {item["path"]: item for item in run.get("checkpoints", [])}
    evidence_owners = {}
    journeys = run.get("journeys", [])
    counts = {"passed": 0, "excluded": 0, "failed": 0, "blocked": 0}
    selected = run.get("selectedJourneys", [])
    recorded = [journey.get("id") for journey in journeys]
    if not selected or len(recorded) != len(set(recorded)) or set(selected) != set(recorded):
        blocked.append("The selected acceptance scope does not match the recorded journeys")
    if not journeys:
        blocked.append("No acceptance journeys selected")
    for journey in journeys:
        status, name = journey.get("status"), journey.get("id", "unknown")
        observed_failure = any(attempt.get("status") == "FAIL" for attempt in journey.get("attempts", []))
        if status == "FAIL" or observed_failure:
            failures.append(f"Journey has an unresolved observed failure: {name}")
            counts["failed"] += 1
            continue
        if status == "EXCLUDED" and name in approvals and journey.get("reason") == approvals[name].get("reason"):
            counts["excluded"] += 1
            continue
        if status != "PASS":
            blocked.append(f"Journey has no approved passing result: {name}")
            counts["blocked"] += 1
            continue
        epoch = journey.get("dataEpoch")
        observation = journey.get("observation")
        observation_valid = isinstance(observation, str) and bool(observation.strip())
        valid = isinstance(epoch, int) and epoch > 0
        kinds, fatal = set(), False
        for evidence in journey.get("evidence", []):
            try:
                actual = evidence_record(root, Path(root) / evidence["path"], evidence.get("reviewed", False))
                checkpoint = checkpoints.get(actual["path"], {})
                valid = valid and checkpoint_matches(actual, checkpoint, evidence, epoch)
                previous_owner = evidence_owners.setdefault(actual["path"], name)
                valid = valid and previous_owner == name
                kinds.add(actual["kind"])
                if checkpoint.get("producer") == "log" and re.search(r"FATAL EXCEPTION|ANR in|Fatal signal", (Path(root) / actual["path"]).read_text(errors="replace")):
                    fatal = True
            except (ValueError, OSError, KeyError):
                valid = False
        if fatal:
            failures.append(f"Application fatal marker in journey evidence: {name}")
            counts["failed"] += 1
        elif not observation_valid:
            blocked.append(f"Journey lacks a nonblank observation: {name}")
            counts["blocked"] += 1
        elif not valid or not {"screenshot", "log"}.issubset(kinds):
            blocked.append(f"Journey lacks unique reviewed capture/log provenance for its data epoch: {name}")
            counts["blocked"] += 1
        else:
            counts["passed"] += 1
    attempts = run.get("instrumentation", [])
    if any(attempt.get("status") == "FAIL" for attempt in attempts):
        failures.append("An observed instrumentation failure remains in this run")
    if any(item.get("fatalMarkers") for item in checkpoints.values() if item.get("producer") == "log"):
        failures.append("A captured application log contains a fatal marker")
    required_attempts = []
    if plan.get("requireFullInstrumentation", True):
        full = [attempt for attempt in attempts if attempt.get("scope") == "full"]
        if not full or full[-1].get("status") != "PASS":
            blocked.append("A complete current-build full instrumentation pass is required")
        else:
            required_attempts.append(full[-1])
    else:
        required_classes = plan.get("requiredInstrumentationClasses", [])
        if not required_classes:
            blocked.append("The impacted whole test classes must be declared")
        for name in required_classes:
            matching = [attempt for attempt in attempts if any(case.get("class") == name for case in attempt.get("cases", []))]
            if not matching or matching[-1].get("status") != "PASS":
                blocked.append(f"Required whole-class instrumentation has not passed: {name}")
            elif matching[-1] not in required_attempts:
                required_attempts.append(matching[-1])
    allowed_skips = set(plan.get("allowedInstrumentationSkips", {}).get(flavor, []))
    for attempt in required_attempts:
        try:
            actual = evidence_record(root, Path(root) / attempt["path"])
            if actual["kind"] != "log" or actual["sha256"] != attempt.get("sha256"):
                raise ValueError("Instrumentation log changed")
            parsed = parse_instrumentation((Path(root) / attempt["path"]).read_text(), attempt.get("exitCode", 1), allowed_skips)
            if parsed["status"] != "PASS":
                blocked.append("Saved instrumentation output does not establish a complete pass")
        except (ValueError, OSError, KeyError):
            blocked.append("Verified original instrumentation output is missing")
    if failures:
        status = "FAIL"
    elif blocked:
        status = "BLOCKED"
    elif counts["excluded"]:
        status = "PASS_WITH_APPROVED_EXCLUSIONS"
    else:
        status = "PASS"
    return {
        "scope": {"kind": "run", "flavor": flavor, "selectedJourneys": selected},
        "overallReadiness": False,
        "status": status,
        "journeys": counts,
        "reasons": failures + blocked,
        "allSelectedJourneysPassed": status == "PASS",
    }

def overall_verdict(build_record, run_paths, plan_path=PLAN):
    build_path = Path(build_record).resolve()
    build_root = owned_directory(build_path.parent)
    build = load_json(build_path)
    current_plan_path, current_plan, current_plan_hash = load_acceptance_plan(plan_path)
    current_source = source_fingerprint()
    reasons, failures, records = [], [], {}
    if build.get("sourceFingerprint") != current_source:
        reasons.append("The build source/configuration fingerprint is stale")
    if build.get("checks", {}).get("status") != "PASS":
        reasons.append("Build/unit/format checks have not passed")
    if len(run_paths) != len(FLAVORS):
        reasons.append(f"Finalization requires exactly {len(FLAVORS)} flavor run records")
    for selector in run_paths:
        run_path = Path(selector).resolve()
        if run_path.name != "run.json":
            reasons.append(f"Not a run.json acceptance record: {run_path}")
            continue
        run_root = owned_directory(run_path.parent)
        output_mismatch = run_root.parent != build_root
        run = load_json(run_path)
        flavor = run.get("flavor")
        if flavor not in FLAVORS:
            reasons.append(f"Run has an unsupported flavor: {flavor}")
            continue
        if flavor in records:
            reasons.append(f"Duplicate run flavor: {flavor}")
            continue
        records[flavor] = (run, run_path, run_root, output_mismatch)
    required = {}
    seen_ids = set()
    catalog = current_plan.get("journeys")
    if not isinstance(catalog, list):
        raise ValueError("The current acceptance plan has no journey catalog")
    for item in catalog:
        if not isinstance(item, dict) or not isinstance(item.get("id"), str) or not isinstance(item.get("flavors"), list):
            raise ValueError("The current acceptance plan contains a malformed journey")
        journey_id = item["id"]
        if journey_id in seen_ids:
            raise ValueError(f"The current acceptance plan repeats journey ID {journey_id}")
        seen_ids.add(journey_id)
        for flavor in FLAVORS:
            if flavor in item["flavors"]:
                required.setdefault(flavor, []).append(journey_id)
    for flavor in FLAVORS:
        required.setdefault(flavor, [])
    result = {
        "scope": {"kind": "overall", "flavors": list(FLAVORS)},
        "status": "BLOCKED",
        "sourceFingerprint": current_source,
        "planSource": {"path": str(current_plan_path), "sha256": current_plan_hash},
        "buildRecord": str(build_path),
        "requiredJourneys": {flavor: sorted(required[flavor]) for flavor in FLAVORS},
        "flavors": {},
        "excludedJourneys": [],
        "reasons": reasons,
    }
    for flavor in FLAVORS:
        record = records.get(flavor)
        if record is None:
            reasons.append(f"Missing required {flavor} flavor run")
            continue
        run, run_path, run_root, output_mismatch = record
        flavor_reasons, flavor_failures = [], []
        if output_mismatch:
            flavor_reasons.append(f"{flavor} run output is outside the build's UAT output directory")
        if run.get("buildRecord") != str(build_path):
            flavor_reasons.append(f"{flavor} run is bound to a different build record")
        run_source = run.get("planSource")
        if not isinstance(run_source, dict) or run_source.get("path") != str(current_plan_path) or run_source.get("sha256") != current_plan_hash:
            flavor_reasons.append(f"{flavor} run is bound to a different acceptance plan")
        selected = run.get("selectedJourneys", [])
        if not isinstance(selected, list) or any(not isinstance(journey_id, str) for journey_id in selected):
            raise ValueError(f"{flavor} run has a malformed selected-journey list")
        applicable = set(required[flavor])
        for journey_id in selected:
            if journey_id not in applicable:
                flavor_reasons.append(f"{flavor} run selected a journey outside the current plan: {journey_id}")
        run_result = acceptance_verdict(run, build, current_source, run_root)
        if run_result["status"] == "FAIL":
            flavor_failures.extend(f"{flavor} run: {reason}" for reason in run_result["reasons"])
            if not run_result["reasons"]:
                flavor_failures.append(f"{flavor} run failed")
        elif run_result["status"] == "BLOCKED":
            flavor_reasons.extend(f"{flavor} run: {reason}" for reason in run_result["reasons"])
            if not run_result["reasons"]:
                flavor_reasons.append(f"{flavor} run is blocked")
        journeys = run.get("journeys", [])
        if not isinstance(journeys, list):
            raise ValueError(f"{flavor} run has a malformed journey record list")
        by_id = {item.get("id"): item for item in journeys if isinstance(item, dict)}
        run_plan = run.get("plan")
        if not isinstance(run_plan, dict):
            run_plan = {}
        approvals = {
            item.get("journey"): item
            for item in run_plan.get("approvedExclusions", [])
            if isinstance(item, dict) and item.get("approval") and item.get("reason")
        }
        for journey_id in required[flavor]:
            journey = by_id.get(journey_id)
            if journey is None:
                flavor_reasons.append(f"{flavor} run is missing required journey: {journey_id}")
                continue
            attempts = journey.get("attempts", [])
            observed_failure = isinstance(attempts, list) and any(
                isinstance(attempt, dict) and attempt.get("status") == "FAIL"
                for attempt in attempts
            )
            if journey.get("status") == "FAIL" or observed_failure:
                flavor_failures.append(f"{flavor} required journey has a sticky failure: {journey_id}")
            elif (
                journey.get("status") == "EXCLUDED"
                and journey_id in approvals
                and journey.get("reason") == approvals[journey_id].get("reason")
            ):
                approval = approvals[journey_id]
                result["excludedJourneys"].append({
                    "flavor": flavor,
                    "journey": journey_id,
                    "approval": approval["approval"],
                    "reason": approval["reason"],
                })
            elif journey.get("status") != "PASS":
                flavor_reasons.append(
                    f"{flavor} required journey is not passing or currently approved excluded: {journey_id}"
                )
        row_status = (
            "FAIL" if flavor_failures
            else "BLOCKED" if flavor_reasons
            else run_result["status"]
        )
        result["flavors"][flavor] = {
            "run": str(run_path),
            "status": row_status,
            "runStatus": run_result["status"],
            "journeys": run_result["journeys"],
            "requiredJourneys": sorted(required[flavor]),
            "selectedJourneys": selected,
            "reasons": list(dict.fromkeys(run_result["reasons"] + flavor_reasons + flavor_failures)),
        }
        reasons.extend(flavor_reasons)
        failures.extend(flavor_failures)
    result["reasons"] = list(dict.fromkeys(reasons + failures))
    result["status"] = (
        "FAIL" if failures
        else "BLOCKED" if reasons
        else "PASS_WITH_APPROVED_EXCLUSIONS" if result["excludedJourneys"]
        else "PASS"
    )
    return result




def aapt_tool():
    tool = shutil.which("aapt2")
    if tool:
        return tool
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    candidates = sorted((Path(sdk) / "build-tools").glob("*/aapt2")) if sdk else []
    if not candidates:
        raise RuntimeError("No existing SDK aapt2 found; select the project's installed Android SDK")
    return str(candidates[-1])


def apk_metadata(path):
    output = require_command([aapt_tool(), "dump", "badging", str(path)])
    package = re.search(r"package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", output)
    if not package:
        raise RuntimeError("APK badging did not provide package/version identity")
    return {"packageName": package[1], "versionCode": package[2], "versionName": package[3]}


def unit_results(flavor):
    files = list((ROOT / f"app/build/test-results/test{flavor.capitalize()}DebugUnitTest").glob("TEST-*.xml"))
    if not files:
        raise RuntimeError(f"No unit result files for {flavor}")
    totals = {key: 0 for key in ("tests", "failures", "errors", "skipped")}
    for file in files:
        suite = ElementTree.parse(file).getroot()
        for key in totals:
            totals[key] += int(suite.get(key, "0"))
    return {"suites": len(files), **totals}


def prepare(args):
    directory = owned_directory(args.output or CAPTURES / "uat" / datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ"))
    require_command(["git", "check-ignore", "--quiet", str(directory.relative_to(ROOT))])
    directory.mkdir(parents=True, exist_ok=False)
    source = source_fingerprint()
    tasks = [f":app:{task}{flavor.capitalize()}Debug{suffix}" for flavor in FLAVORS for task, suffix in (("assemble", ""), ("assemble", "AndroidTest"), ("test", "UnitTest"))]
    command = [str(ROOT / "gradlew"), *tasks, ":app:spotlessCheck", "--no-daemon", "--max-workers=1", "-Dorg.gradle.parallel=false", "--console=plain", "--quiet"]
    code, output = execute(command, args.timeout)
    (directory / "build.log").write_text(sanitize_text(output))
    record = {"schemaVersion": 1, "sourceFingerprint": source, "command": command, "checks": {"status": "BLOCKED", "exitCode": code}, "flavors": {}}
    if code == 0 and source == source_fingerprint():
        for flavor in FLAVORS:
            apk = ROOT / f"app/build/outputs/apk/{flavor}/debug/{flavor}-debug.apk"
            test_apk = ROOT / f"app/build/outputs/apk/androidTest/{flavor}/debug/app-{flavor}-debug-androidTest.apk"
            units = unit_results(flavor)
            record["flavors"][flavor] = {"apk": str(apk), "testApk": str(test_apk), "apkSha256": digest(apk), "testApkSha256": digest(test_apk), "metadata": apk_metadata(apk), "units": units}
        units_ok = all(item["units"]["tests"] > 0 and item["units"]["failures"] == 0 and item["units"]["errors"] == 0 for item in record["flavors"].values())
        record["checks"]["status"] = "PASS" if units_ok else "FAIL"
    save_json(directory / "build.json", record)
    print(json.dumps({"buildRecord": str(directory / "build.json"), "checks": record["checks"]}))
    return 0 if record["checks"]["status"] == "PASS" else 1


@contextmanager
def device_lease(serial):
    directory = CAPTURES / ".uat-device-locks"
    directory.mkdir(parents=True, exist_ok=True)
    path = directory / (hashlib.sha256(serial.encode()).hexdigest()[:16] + ".lock")
    with path.open("a+") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError as error:
            raise RuntimeError("Another UAT command owns this device; do not run concurrent UI automation") from error
        try:
            yield
        finally:
            fcntl.flock(lock, fcntl.LOCK_UN)


def verify_installed_identity(run):
    package = run["plan"]["packageName"]
    installed = adb(run, "shell", "dumpsys", "package", package)
    version = re.search(r"versionName=([^\s]+)", installed)
    if not version or version[1] != run["artifact"]["versionName"]:
        raise RuntimeError("Installed flavor/version changed during this UAT run")
    paths = adb(run, "shell", "pm", "path", package).splitlines()
    base = next((path.removeprefix("package:") for path in paths if path.endswith("/base.apk")), None)
    if base is None:
        raise RuntimeError("The installed base APK could not be identified")
    output = adb(run, "shell", "sha256sum", base).split()
    if not output or output[0] != run["artifact"]["sha256"]:
        raise RuntimeError("Installed APK bytes do not match this run")


def adb(run, *arguments, timeout=120):
    return require_command(["adb", "-s", run["serial"], *arguments], timeout)


def reset_app(run):
    package = run["plan"]["packageName"]
    verify_installed_identity(run)
    if adb(run, "get-state").strip() != "device":
        raise RuntimeError("The selected existing device is not ready")
    if adb(run, "shell", "pm", "clear", package).strip() != "Success":
        raise RuntimeError("Application data was not cleared")
    component = adb(run, "shell", "cmd", "package", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", package).strip().splitlines()[-1]
    if "/" not in component:
        raise RuntimeError("No launcher activity resolved")
    adb(run, "shell", "am", "start", "-W", "-n", component)
    run["dataEpoch"] = run.get("dataEpoch", 0) + 1
    run.pop("lastProcessId", None)
    run.pop("lastProcessIdentity", None)
    run.pop("processIdentityError", None)
    live_process_id(run)


def start(args):
    build_path = Path(args.build_record).resolve()
    plan_path, plan, plan_hash = load_acceptance_plan(args.plan)
    build = load_json(build_path)
    if build.get("checks", {}).get("status") != "PASS" or build.get("sourceFingerprint") != source_fingerprint():
        raise RuntimeError("Prepare a successful current-source build first")
    item = build["flavors"][args.flavor]
    if digest(item["apk"]) != item["apkSha256"] or digest(item["testApk"]) != item["testApkSha256"]:
        raise RuntimeError("Build outputs changed after preparation")
    available = {journey["id"]: journey for journey in plan["journeys"] if args.flavor in journey["flavors"]}
    selected = args.journeys.split(",") if args.journeys else list(available)
    if not selected or set(selected) - set(available):
        raise ValueError("Journey selection must name applicable entries in the plan")
    excluded = set(args.exclude.split(",")) if args.exclude else set()
    if excluded - set(selected) or (excluded and (not args.approval or not args.exclusion_reason)):
        raise ValueError("Each excluded selected journey needs explicit user approval and a reason")
    plan["approvedExclusions"] = [{"journey": name, "approval": args.approval, "reason": args.exclusion_reason} for name in sorted(excluded)]
    name = args.name or f"{args.flavor}-{datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ')}"
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]*", name):
        raise ValueError("Run name must be a simple directory name")
    directory = owned_directory(build_path.parent / name)
    directory.mkdir(exist_ok=False)
    run = {"schemaVersion": 1, "flavor": args.flavor, "serial": args.serial, "sourceFingerprint": build["sourceFingerprint"], "buildRecord": str(build_path), "planSource": {"path": str(plan_path), "sha256": plan_hash}, "artifact": {"sha256": item["apkSha256"], **item["metadata"]}, "selectedJourneys": selected, "plan": plan, "startedAt": datetime.now(timezone.utc).isoformat(), "journeys": [{**available[name], "status": "EXCLUDED" if name in excluded else "PENDING", "reason": args.exclusion_reason if name in excluded else None, "evidence": [], "attempts": []} for name in selected], "instrumentation": []}
    run["checkpoints"] = []
    if item["metadata"]["packageName"] != plan["packageName"]:
        raise RuntimeError("APK package does not match acceptance plan")
    adb(run, "install", "-r", item["apk"])
    installed = adb(run, "shell", "dumpsys", "package", plan["packageName"])
    version = re.search(r"versionName=([^\s]+)", installed)
    if not version or version[1] != item["metadata"]["versionName"]:
        raise RuntimeError("Installed flavor/version does not match the selected APK")
    run["installedVersion"] = version[1]
    run["deviceApi"] = adb(run, "shell", "getprop", "ro.build.version.sdk").strip()
    reset_app(run)
    save_json(directory / "run.json", run)
    print(json.dumps({"run": str(directory / "run.json"), "flavor": args.flavor, "installedVersion": run["installedVersion"], "api": run["deviceApi"]}))
    return 0


def operate(args):
    if args.command == "capture" and digest(Path(__file__)) != RUNNER_SHA256:
        raise RuntimeError("UAT runner changed since startup; evidence was not recorded")
    path = owned_directory(Path(args.run).resolve().parent) / "run.json"
    run = load_json(path)
    build = load_json(run["buildRecord"])
    root = path.parent
    if args.command == "verdict":
        result = acceptance_verdict(run, build, source_fingerprint(), root)
        save_json(root / "verdict.json", result)
        print(json.dumps(result))
        return 0 if result["status"] in ("PASS", "PASS_WITH_APPROVED_EXCLUSIONS") else 1
    if run["sourceFingerprint"] != source_fingerprint():
        raise RuntimeError("Sources/configuration changed; prepare and start a new build-bound run")
    if args.command not in ("record", "reset"):
        verify_installed_identity(run)
    if args.command == "reset":
        reset_app(run)
    elif args.command == "capture":
        name = args.name
        if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]*", name):
            raise ValueError("Capture name must be a simple filename stem")
        target = root / f"{name}.png"
        if target.exists() or target.is_symlink() or any(
            checkpoint.get("path") == target.name for checkpoint in run.get("checkpoints", [])
        ):
            raise ValueError("Evidence is append-only; use a new capture name")
        runner_path = Path(__file__)
        runner_sha256 = RUNNER_SHA256
        image_fd, image_name = tempfile.mkstemp(prefix=".uat-capture-", suffix=".png", dir=root)
        image_temp = Path(image_name)
        manifest_temp = None
        committed = False
        try:
            with os.fdopen(image_fd, "wb") as image:
                try:
                    result = subprocess.run(
                        ["adb", "-s", run["serial"], "exec-out", "screencap", "-p"],
                        cwd=ROOT, stdout=image, stderr=subprocess.PIPE, timeout=120, check=False,
                    )
                except subprocess.TimeoutExpired as error:
                    raise RuntimeError("ADB screenshot timed out") from error
            if result.returncode:
                error = (result.stderr or b"").decode(errors="replace")
                raise RuntimeError(f"ADB screenshot failed ({result.returncode}): {sanitize_text(error[-2000:])}")
            evidence_record(root, image_temp)
            os.link(image_temp, target)
            live_process_id(run)
            checkpoint = register_checkpoint(
                run, root, target, "capture",
                captureBackend="adb-exec-out-screencap",
                runnerSha256=runner_sha256,
            )
            manifest_fd, manifest_name = tempfile.mkstemp(prefix=".uat-run-", suffix=".json", dir=root)
            os.close(manifest_fd)
            manifest_temp = Path(manifest_name)
            save_json(manifest_temp, run)
            os.chmod(manifest_temp, path.stat().st_mode & 0o777)
            if digest(runner_path) != runner_sha256:
                raise RuntimeError("UAT runner changed during capture; evidence was not recorded")
            os.replace(manifest_temp, path)
            committed = True
            print(json.dumps(checkpoint))
            return 0
        finally:
            if not committed and (manifest_temp is None or manifest_temp.exists()):
                try:
                    image_stat = image_temp.stat()
                    target_stat = target.lstat()
                except FileNotFoundError:
                    pass
                else:
                    if (image_stat.st_dev, image_stat.st_ino) == (target_stat.st_dev, target_stat.st_ino):
                        target.unlink()
            if manifest_temp is not None:
                manifest_temp.unlink(missing_ok=True)
            image_temp.unlink(missing_ok=True)
    elif args.command == "log":
        target = root / f"{args.name}.log"
        if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]*", args.name) or target.exists():
            raise ValueError("Use a new simple log filename stem")
        live_pid = live_process_id(run)
        pid = live_pid or run.get("lastProcessId")
        if not pid or not str(pid).isdecimal():
            raise RuntimeError("No current or previously owned application PID is available for a checkpoint")
        identity = run.get("lastProcessIdentity")
        owned = (
            bool(identity) and identity.get("pid") == pid
            and identity.get("dataEpoch") == run["dataEpoch"]
            and identity.get("clockSampleOrder") == PROCESS_CLOCK_ORDER
        )
        if owned:
            output = adb(run, "logcat", "-d", "-v", "epoch", "-b", "main", "-b", "system", "-b", "crash", "-t", "2000", f"--pid={pid}", f"--uid={identity['uid']}")
            try:
                output = process_log_output(output, identity["notBeforeEpoch"])
            except ValueError as error:
                owned = False
                run["processIdentityError"] = str(error)
        else:
            output = adb(run, "logcat", "-d", "-b", "main", "-b", "system", "-b", "crash", "-t", "2000", f"--pid={pid}")
        target.write_text(sanitize_text(output))
        checkpoint = register_checkpoint(
            run, root, target, "log" if owned else "diagnostic-log",
            processId=pid, processAlive=live_pid is not None,
            processIdentity=identity if owned else None,
            ownershipError=run.get("processIdentityError") if not owned else None,
            fatalMarkers=re.findall(r"FATAL EXCEPTION|ANR in|Fatal signal", output),
        )
        print(json.dumps(checkpoint))
    elif args.command == "fixtures":
        if not shutil.which("ffmpeg"):
            raise RuntimeError("Media UAT needs an existing ffmpeg; no tool will be installed automatically")
        directory = (root / "fixtures").resolve()
        if not directory.is_relative_to(root.resolve()):
            raise ValueError("Fixture directory must remain inside this run")
        directory.mkdir(exist_ok=True)
        package = run["plan"]["packageName"]
        app_directory = adb(run, "shell", "run-as", package, "pwd").strip()
        adb(run, "shell", "run-as", package, "mkdir", "-p", "files/uat")
        specifications = [
            ("image-grid.png", "testsrc2=size=1200x1800:rate=1", ["-frames:v", "1"]),
            ("animated-grid.gif", "testsrc2=size=480x480:rate=3", ["-t", "2"]),
            ("video-pattern.mp4", "testsrc2=size=640x360:rate=24", ["-t", "45", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-movflags", "+faststart"]),
        ]
        fixtures = []
        invocation = uuid4().hex
        staging_directory = f"/data/local/tmp/anitrend-uat-{invocation}"
        adb(run, "shell", "mkdir", staging_directory)
        try:
            for name, source, options in specifications:
                target = directory / name
                if not target.exists():
                    pending = target.with_name(f"{target.stem}-{invocation}{target.suffix}")
                    try:
                        require_command(["ffmpeg", "-hide_banner", "-loglevel", "error", "-n", "-f", "lavfi", "-i", source, *options, str(pending)])
                        pending.replace(target)
                    finally:
                        pending.unlink(missing_ok=True)
                staged = f"{staging_directory}/{name}"
                adb(run, "push", str(target), staged)
                adb(run, "shell", "run-as", package, "cp", staged, f"files/uat/{name}")
                fixtures.append({"path": str(target.relative_to(root)), "sha256": digest(target), "uri": f"file://{app_directory}/files/uat/{name}"})
        finally:
            adb(run, "shell", "rm", "-r", staging_directory)
        run["fixtures"] = fixtures
        print(json.dumps(fixtures))
    elif args.command == "record":
        journey = next((item for item in run["journeys"] if item["id"] == args.journey), None)
        if journey is None:
            raise ValueError("Journey was not selected for this run")
        if not isinstance(args.observation, str) or not args.observation.strip():
            raise ValueError("A journey observation must contain non-whitespace text")
        if args.status in ("BLOCKED", "EXCLUDED") and not args.reason:
            raise ValueError("A blocked/excluded result needs its exact reason")
        if args.status == "EXCLUDED" and not any(item["journey"] == args.journey for item in run["plan"].get("approvedExclusions", [])):
            raise ValueError("No explicit user exclusion approval exists for this journey")
        if args.status == "PASS" and any(attempt.get("status") == "FAIL" for attempt in journey["attempts"]):
            raise ValueError("An observed failure stays failed in this run; preserve it and start a new run after resolving its cause")
        if args.status == "PASS" and (not args.reviewed or not args.evidence):
            raise ValueError("A passing result requires actually reviewed capture and application-log evidence")
        checkpoints = {item["path"]: item for item in run.get("checkpoints", [])}
        evidence = []
        for name in args.evidence or []:
            actual = evidence_record(root, root / name, args.reviewed)
            checkpoint = checkpoints.get(actual["path"])
            if not checkpoint or checkpoint["dataEpoch"] != run["dataEpoch"] or checkpoint["sha256"] != actual["sha256"]:
                raise ValueError("Evidence must come from this data epoch's registered capture/log commands")
            if args.status == "PASS" and not checkpoint_matches(actual, checkpoint, actual, run["dataEpoch"]):
                raise ValueError("PASS evidence requires a reviewed runner capture/log checkpoint")
            evidence.append(actual)
        if args.status == "PASS":
            if not {"screenshot", "log"}.issubset({item["kind"] for item in evidence}):
                raise ValueError("PASS requires both screenshot and application-log checkpoints")
            owners = {
                item["path"]: other["id"]
                for other in run["journeys"] if other["id"] != args.journey and other.get("status") == "PASS"
                for item in other.get("evidence", [])
            }
            reused = {item["path"]: owners[item["path"]] for item in evidence if item["path"] in owners}
            if reused:
                raise ValueError(f"Checkpoint evidence already belongs to another passing journey: {reused}")
        result = {"status": args.status, "observation": args.observation, "reason": args.reason, "evidence": evidence, "recordedAt": datetime.now(timezone.utc).isoformat(), "dataEpoch": run.get("dataEpoch", 0)}
        journey["attempts"].append(result)
        journey.update(result)
    elif args.command == "instrument":
        item = build["flavors"][run["flavor"]]
        if digest(item["apk"]) != run["artifact"]["sha256"] or digest(item["testApk"]) != item["testApkSha256"]:
            raise RuntimeError("APK/test APK no longer match this build")
        require_command(["argent", "run", "stop-all-simulator-servers", "--args", json.dumps({"devices": [run["serial"]]})])
        adb(run, "shell", "am", "force-stop", "com.argent.androiddevtools")
        adb(run, "shell", "am", "force-stop", run["plan"]["packageName"])
        adb(run, "shell", "pm", "clear", run["plan"]["packageName"])
        adb(run, "install", "-r", item["testApk"])
        adb(run, "shell", "pm", "clear", run["plan"]["instrumentationRunner"].split("/")[0])
        command = ["adb", "-s", run["serial"], "shell", "am", "instrument", "-w", "-r"]
        if args.classes:
            if not all(re.fullmatch(r"[A-Za-z_][\w.]*", name) for name in args.classes.split(",")):
                raise ValueError("Select complete class names, not individual methods")
            command.extend(["-e", "class", args.classes])
        command.append(run["plan"]["instrumentationRunner"])
        code, output = execute(command, args.timeout)
        if code == 124:
            adb(run, "shell", "am", "force-stop", run["plan"]["packageName"])
        target = root / f"instrumentation-{len(run['instrumentation']) + 1:02d}.log"
        target.write_text(sanitize_text(output))
        allowed = set(run["plan"].get("allowedInstrumentationSkips", {}).get(run["flavor"], []))
        result = {"scope": args.classes or "full", "path": target.name, "sha256": digest(target), "freshAppData": True, **parse_instrumentation(output, code, allowed)}
        run["instrumentation"].append(result)
        run["dataEpoch"] = run.get("dataEpoch", 0) + 1
        save_json(path, run)
        print(json.dumps({key: value for key, value in result.items() if key != "cases"}))
        return 0 if result["status"] == "PASS" else 1
    save_json(path, run)
    return 0


def finalize(args):
    build_path = Path(args.build_record).resolve()
    result = overall_verdict(build_path, args.runs, args.plan)
    output = owned_directory(build_path.parent) / "final-verdict.json"
    result["output"] = str(output)
    save_json(output, result)
    print(json.dumps(result))
    return 0 if result["status"] in ("PASS", "PASS_WITH_APPROVED_EXCLUSIONS") else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    build = commands.add_parser("prepare", help="Build both flavors, tests and unit gates; record source/config/APK identity")
    build.add_argument("--output", type=Path)
    build.add_argument("--timeout", type=int, default=1800)
    create = commands.add_parser("start", help="Install a verified flavor and launch with fresh app data, preserving Chrome")
    create.add_argument("--build-record", required=True)
    create.add_argument("--plan", type=Path, default=PLAN)
    create.add_argument("--flavor", choices=FLAVORS, required=True)
    create.add_argument("--serial", required=True)
    create.add_argument("--name")
    create.add_argument("--journeys", help="Comma-separated impacted journey IDs; default is the entire flavor matrix")
    create.add_argument("--exclude", help="Comma-separated selected IDs explicitly excluded by the user for THIS run")
    create.add_argument("--approval", help="Verbatim current user approval reference; never invent an approval")
    create.add_argument("--exclusion-reason")
    aggregate = commands.add_parser("finalize", help="Require complete current-plan coverage from both flavor runs")
    aggregate.add_argument("--build-record", required=True)
    aggregate.add_argument("--runs", nargs="+", required=True, help="Exactly one run.json for each required flavor")
    aggregate.add_argument("--plan", type=Path, default=PLAN)
    for name in ("reset", "capture", "log", "fixtures", "record", "instrument", "verdict"):
        command = commands.add_parser(name)
        command.add_argument("run", help="Path to this run's run.json")
        if name in ("capture", "log"):
            command.add_argument("name")
        if name == "record":
            command.add_argument("journey")
            command.add_argument("--status", choices=("PASS", "FAIL", "BLOCKED", "EXCLUDED"), required=True)
            command.add_argument("--observation", required=True)
            command.add_argument("--reason")
            command.add_argument("--evidence", nargs="+")
            command.add_argument("--reviewed", action="store_true", help="Only after actually reading the screenshot/log evidence")
        if name == "instrument":
            command.add_argument("--classes", help="Comma-separated complete test classes; omitted means full suite")
            command.add_argument("--timeout", type=int, default=1800)
    args = parser.parse_args()
    try:
        if args.command == "finalize":
            return finalize(args)
        if args.command == "prepare":
            return prepare(args)
        if args.command == "start":
            serial = args.serial
        else:
            run_path = Path(args.run).resolve()
            owned_directory(run_path.parent)
            if run_path.name != "run.json":
                raise ValueError("Select the exact run.json for this acceptance run")
            serial = load_json(run_path)["serial"]
        with device_lease(serial):
            return start(args) if args.command == "start" else operate(args)
    except (OSError, ValueError, KeyError, RuntimeError, ElementTree.ParseError) as error:
        print(sanitize_text(str(error)), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
