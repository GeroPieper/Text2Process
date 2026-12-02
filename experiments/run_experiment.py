import os
import json
import subprocess
import argparse
import sys
from pathlib import Path
from tempfile import mkdtemp
from datetime import datetime, timezone
from time import perf_counter


PROJECT_ROOT = Path(__file__).resolve().parents[1]
JAVA = Path.home() / ".jdks" / "corretto-1.8.0_514" / "bin" / "java.exe"
MAIN_CLASS = "com.inubit.research.textToProcess.ResearchMain"
JAVA_TIMEOUT_SECONDS = 180

STAGES = (
    "sentence_analysis",
    "reference_resolution",
    "marker_detection",
    "action_combination",
    "action_linking",
    "flow_construction",
)


def validate_snapshots(experiment_dir: Path) -> None:
    snapshot_dirs = [path for path in experiment_dir.glob("run-*") if path.is_dir()]
    if len(snapshot_dirs) != 1:
        raise ValueError(f"Expected one Java snapshot directory in {experiment_dir}")

    snapshots = sorted(snapshot_dirs[0].glob("*.json"))
    expected_names = [
        f"{number:02d}_{stage}.json"
        for number, stage in enumerate(STAGES, start=1)
    ]
    if [path.name for path in snapshots] != expected_names:
        raise ValueError(f"Incomplete or unexpected snapshots in {snapshot_dirs[0]}")

    for stage, path in zip(STAGES, snapshots):
        snapshot = json.loads(path.read_text(encoding="utf-8"))
        expected_status = "skipped" if snapshot["variant"] == "off" else "success"
        if snapshot.get("stage") != stage or snapshot.get("status") != expected_status:
            raise ValueError(f"Unexpected stage or status in {path.name}")

def execute_java(command: list[str], experiment_dir: Path) -> None:
    report = {
        "run_id": experiment_dir.name,
        "started_at": datetime.now(timezone.utc).isoformat(),
        "status": "failed",
        "java_exit_code": None,
        "java_wall_seconds": None,
        "timeout_seconds": JAVA_TIMEOUT_SECONDS,
    }

    try:
        with (
            (experiment_dir / "stdout.log").open("wb") as stdout,
            (experiment_dir / "stderr.log").open("wb") as stderr,
        ):
            started = perf_counter()
            try:
                result = subprocess.run(
                    command,
                    cwd=PROJECT_ROOT,
                    stdout=stdout,
                    stderr=stderr,
                    timeout=JAVA_TIMEOUT_SECONDS,
                )
            finally:
                report["java_wall_seconds"] = perf_counter() - started

        report["java_exit_code"] = result.returncode
        result.check_returncode()
        validate_snapshots(experiment_dir)
        report["status"] = "success"

    except (Exception, KeyboardInterrupt) as e:
        if isinstance(e, subprocess.TimeoutExpired):
            report["status"] = "timeout"
        report["error"] = "timeout"
        raise
    finally:
        (experiment_dir / "run.json").write_text(
            json.dumps(report, indent=2) + "\n",
            encoding="utf-8",
        )


def run_java(input_file: Path, config_file: Path, experiment_dir: Path) -> None:
    classpath_entries = [
        "out/production/Text2Process",
        "lib/stanford-parser.jar",
        "lib/stanford-parser-2010-08-16.jar",
        "lib/itextpdf-5.5.7.jar",
        "lib/processeditor.jar",
        "lib/jaxen-1.1.6.jar",
        "lib/dom4j-2.0.0-RC1.jar",
        "WordNet/jwnl14-rc2/lib/junit-4.1.jar",
        "WordNet/jwnl14-rc2/lib/jwnl.jar",
        "WordNet/jwnl14-rc2/lib/commons-logging.jar",
        "out/production/jwnl14-rc3",
        "lib/gson-2.10.1.jar",
    ]

    config_bytes = (PROJECT_ROOT / config_file).read_bytes()

    input_copy = experiment_dir / "input.txt"
    input_copy.write_bytes((PROJECT_ROOT / input_file).read_bytes())

    output_path = experiment_dir.relative_to(PROJECT_ROOT).as_posix()
    effective_config = experiment_dir / "effective.properties"
    effective_config.write_bytes(
        config_bytes + f"\n\nsnapshot_dir={output_path}\n".encode("ascii")
    )
    print(f"Experiment directory: {experiment_dir}", flush=True)

    command = [
        str(JAVA),
        "-cp",
        os.pathsep.join(classpath_entries),
        MAIN_CLASS,
        str(input_copy),
        str(effective_config),
    ]

    execute_java(command, experiment_dir)
    print("All six snapshots verified.")


def main() -> int:
    parser = argparse.ArgumentParser(description="Run Text2Process experiments.")
    parser.add_argument(
        "--inputs",
        nargs="+",
        type=Path,
        default=[Path("experiments/inputs/mbm.txt")],
        help="One or more input text files",
    )
    parser.add_argument(
        "--configs",
        nargs="+",
        type=Path,
        default=[Path("experiments/configurations/friedrich.properties")],
        help="One or more Java properties files",
    )
    args = parser.parse_args()

    results_dir = PROJECT_ROOT / "experiments" / "results"
    results_dir.mkdir(parents=True, exist_ok=True)

    runs = []
    failed = 0
    total = len(args.inputs) * len(args.configs)

    for input_file in args.inputs:
        for config_file in args.configs:
            print(f"\n{input_file} / {config_file}", flush=True)
            try:
                experiment_dir = Path(mkdtemp(prefix="experiment-", dir=results_dir))
                runs.append((input_file, config_file, experiment_dir))
                run_java(input_file, config_file, experiment_dir)
            except Exception as e:
                failed += 1
                print(f"Run failed: {e}", file=sys.stderr, flush=True)

    print(f"\nResult folders:")
    for input_file, config_file, experiment_dir in runs:
        folder = experiment_dir.relative_to(PROJECT_ROOT)
        print(f"{input_file} | {config_file} -> {folder}")

    print(f"\nSuccessful runs: {total - failed}/{total}")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())

"""
py .\run_experiment.py --inputs experiments/inputs/input_01.txt experiments/inputs/input_02.txt --configs experiments/configurations/friedrich.properties experiments/configurations/friedrich_corenlp.properties
"""