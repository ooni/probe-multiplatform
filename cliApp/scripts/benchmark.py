#!/usr/bin/env python3
"""Benchmark the ooniprobe CLI: CPU, memory and disk usage per command.

Runs each scenario N times against one or more CLI builds (JVM `installDist` start script and/or
GraalVM native binary) in a throwaway OONI_HOME, and reports per scenario:

  wall      elapsed wall-clock time (s)
  user/sys  CPU time in user / kernel mode (s)
  cpu%      (user + sys) / wall * 100  (>100% = more than one core busy)
  rss       peak resident memory (MB), from the kernel's rusage max RSS
  read/write  bytes the process read from / wrote to disk (MB). macOS: proc_pid_rusage
            ri_diskio_bytes*; Linux: /proc/<pid>/io read_bytes/write_bytes. Page-cache hits
            are not counted as reads.
  home+     growth of OONI_HOME after the run (KB, max across runs: usually only the first grows)
  tmp+      ooni* entries the run left behind in $TMPDIR (count / KB, max across runs), e.g.
            extracted native libraries that were not cleaned up

Stats are taken with os.wait4() on the child process, so they cover only the CLI process (for the
JVM build, the JVM started by the start script via `exec`). No third-party dependencies.

Network scenarios (geoip, run) talk to the OONI backend. Measurements use --no-collector and
--no-creds, so nothing is uploaded.

Group scenarios (run-websites, run-im, run-circumvention, run-performance, run-middlebox,
run-experimental) run each group with no arguments, i.e. the full default test list for that
group. They take minutes (performance runs ndt/dash and uses real bandwidth), so they repeat
--group-runs times (default 1). Pick some with --groups, or skip them all with --no-groups.
run-websites passes --max-runtime (default 90 s, like the apps): without it the CLI measures every
check-in URL, which takes hours. Use --websites-max-runtime 0 to benchmark the unbounded run.

Examples:
  ./gradlew :cliApp:installDist :cliApp:nativeCompile
  python3 cliApp/scripts/benchmark.py                       # both builds, default scenarios
  python3 cliApp/scripts/benchmark.py --runs 10 --offline   # skip network scenarios
  python3 cliApp/scripts/benchmark.py --build native --urls 5 --json out.json
  python3 cliApp/scripts/benchmark.py --groups im circumvention --group-runs 2
  python3 cliApp/scripts/benchmark.py --no-groups                 # quick: skip full group runs
"""

import argparse
import ctypes
import ctypes.util
import json
import os
import platform
import shutil
import statistics
import subprocess
import sys
import tempfile
import time

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
BUILDS = {
    "jvm": os.path.join(ROOT, "cliApp/build/install/ooniprobe/bin/ooniprobe"),
    "native": os.path.join(ROOT, "cliApp/build/native/nativeCompile/ooniprobe"),
}
GROUPS = ["websites", "im", "circumvention", "performance", "middlebox", "experimental"]
DEFAULT_URLS = [
    "https://example.com",
    "https://ooni.org",
    "https://www.wikipedia.org",
    "https://www.torproject.org",
    "https://www.eff.org",
]
# ru_maxrss is bytes on macOS, kilobytes on Linux.
MAXRSS_TO_MB = 1 / (1024 * 1024) if sys.platform == "darwin" else 1 / 1024


class _RusageInfoV2(ctypes.Structure):
    _fields_ = [("ri_uuid", ctypes.c_uint8 * 16)] + [
        (name, ctypes.c_uint64)
        for name in (
            "ri_user_time", "ri_system_time", "ri_pkg_idle_wkups", "ri_interrupt_wkups",
            "ri_pageins", "ri_wired_size", "ri_resident_size", "ri_phys_footprint",
            "ri_proc_start_abstime", "ri_proc_exit_abstime", "ri_child_user_time",
            "ri_child_system_time", "ri_child_pkg_idle_wkups", "ri_child_interrupt_wkups",
            "ri_child_pageins", "ri_child_elapsed_abstime", "ri_diskio_bytesread",
            "ri_diskio_byteswritten",
        )
    ]


_libproc = ctypes.CDLL(ctypes.util.find_library("proc")) if sys.platform == "darwin" else None


def disk_io_bytes(pid):
    """Disk bytes (read, written) of an exited-but-not-reaped child, or (None, None)."""
    if _libproc is not None:
        info = _RusageInfoV2()
        if _libproc.proc_pid_rusage(pid, 2, ctypes.byref(info)) == 0:  # RUSAGE_INFO_V2
            return info.ri_diskio_bytesread, info.ri_diskio_byteswritten
        return None, None
    try:
        with open(f"/proc/{pid}/io") as f:
            fields = dict(line.split(": ") for line in f.read().splitlines())
        return int(fields["read_bytes"]), int(fields["write_bytes"])
    except (OSError, KeyError, ValueError):
        return None, None


def dir_size_kb(path):
    total = 0
    for dirpath, _, files in os.walk(path):
        for name in files:
            try:
                total += os.lstat(os.path.join(dirpath, name)).st_size
            except OSError:
                pass
    return total / 1024


def tmp_snapshot(tmp):
    entries = {}
    for name in os.listdir(tmp):
        if not name.startswith("ooni"):
            continue
        full = os.path.join(tmp, name)
        entries[name] = dir_size_kb(full) if os.path.isdir(full) else os.path.getsize(full) / 1024
    return entries


def run_once(cmd, env, tmp):
    home = env["OONI_HOME"]
    home_before = dir_size_kb(home)
    tmp_before = tmp_snapshot(tmp)
    start = time.perf_counter()
    proc = subprocess.Popen(cmd, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    stderr_chunks = []
    # Drain stderr, wait for exit WITHOUT reaping (so per-process disk counters are still
    # readable), then reap with wait4 to get the child's exact rusage.
    for chunk in iter(lambda: proc.stderr.read(65536), b""):
        stderr_chunks.append(chunk)
    os.waitid(os.P_PID, proc.pid, os.WEXITED | os.WNOWAIT)
    wall = time.perf_counter() - start
    read_b, write_b = disk_io_bytes(proc.pid)
    _, status, usage = os.wait4(proc.pid, 0)
    proc.returncode = os.waitstatus_to_exitcode(status)
    new_tmp = {k: v for k, v in tmp_snapshot(tmp).items() if k not in tmp_before}
    return {
        "exit": proc.returncode,
        "wall": wall,
        "user": usage.ru_utime,
        "sys": usage.ru_stime,
        "cpu_pct": (usage.ru_utime + usage.ru_stime) / wall * 100 if wall else 0,
        "rss_mb": usage.ru_maxrss * MAXRSS_TO_MB,
        "read_mb": (read_b if read_b is not None else usage.ru_inblock * 512) / 1e6,
        "write_mb": (write_b if write_b is not None else usage.ru_oublock * 512) / 1e6,
        "home_kb": dir_size_kb(home) - home_before,
        "tmp_kb": sum(new_tmp.values()),
        "tmp_n": len(new_tmp),
        "tmp_entries": sorted(new_tmp),
        "stderr_tail": b"".join(stderr_chunks).decode(errors="replace")[-400:],
    }


def scenarios(args):
    urls = (DEFAULT_URLS * ((args.urls // len(DEFAULT_URLS)) + 1))[: args.urls]
    inputs = [x for u in urls for x in ("--input", u)]
    run = ["run", "websites", "--batch", *inputs, "--no-collector", "--no-creds"]
    # (name, argv, kind) with kind in {"local", "network", "group"}. Order matters: later scenarios
    # rely on earlier state (onboarding, stored results).
    groups = [] if args.no_groups else (args.groups or GROUPS)
    group_items = [
        (
            f"run-{group}",
            ["run", group, "--batch", "--no-collector", "--no-creds"]
            + (["--max-runtime", str(args.websites_max_runtime)] if group == "websites" else []),
            "group",
        )
        for group in groups
    ]
    items = [
        ("version", ["version"], "local"),
        ("help", ["help"], "local"),
        ("info", ["info", "--json"], "local"),
        ("list-empty", ["list", "--json"], "local"),
        ("onboard", ["onboard", "--yes"], "local"),
        ("autorun-status", ["autorun", "status"], "local"),
        ("geoip", ["geoip", "--json"], "network"),
        (f"run-websites-{args.urls}", run, "network"),
        *group_items,
        ("list-results", ["list", "--json"], "local"),
        ("show", ["show", "1"], "local"),
    ]
    # `show 1` needs the measurement stored by a run scenario.
    return [s for s in items if not (args.offline and (s[2] != "local" or s[0] == "show"))]


def summarize(samples):
    keys = ["wall", "user", "sys", "cpu_pct", "rss_mb", "read_mb", "write_mb", "home_kb", "tmp_kb", "tmp_n"]
    out = {}
    for key in keys:
        values = [s[key] for s in samples]
        out[key] = {
            "median": statistics.median(values),
            "min": min(values),
            "max": max(values),
        }
    out["failures"] = sum(1 for s in samples if s["exit"] != 0)
    return out


def fmt_row(build, name, summary, runs):
    m = {k: v["median"] for k, v in summary.items() if isinstance(v, dict)}
    mx = {k: v["max"] for k, v in summary.items() if isinstance(v, dict)}
    fail = f"  FAIL x{summary['failures']}" if summary["failures"] else ""
    tmp = f"{mx['tmp_n']:.0f}/{mx['tmp_kb']:.0f}"
    return (
        f"{build:<7}{name:<20}{runs:>4}{m['wall']:>8.2f}{m['user']:>7.2f}{m['sys']:>6.2f}"
        f"{m['cpu_pct']:>6.0f}{m['rss_mb']:>8.1f}{m['read_mb']:>9.1f}{m['write_mb']:>9.1f}"
        f"{mx['home_kb']:>9.1f}{tmp:>10}{fail}"
    )


LEGEND = """
How to read the columns (medians over the runs; home+ and tmp+ show the max):
  wall s     Elapsed time from start to exit. What a user waits for. Network scenarios are
             dominated by network latency, so expect variance between runs.
  user/sys   CPU seconds spent in the process's own code (user) and in the kernel on its behalf
             (sys: file and network I/O, memory mapping). Includes all threads, so it can exceed
             wall time.
  cpu%       (user + sys) / wall. 100% = one core busy the whole time; above 100% = several
             threads in parallel (typical of JVM startup: JIT and GC threads); low values = mostly
             waiting (network, disk).
  rss MB     Peak resident memory: the most physical RAM the process held at any point. Includes
             the JVM heap, JIT code, native libraries and the Go engine's memory.
  read MB    Bytes actually read from disk. Reads served from the OS page cache don't count, so
             repeated runs usually show ~0.
  write MB   Bytes written to disk (database, measurement files, caches, extracted libraries).
  home+KB    How much OONI_HOME grew (database + stored measurements). Usually only the first run
             of a scenario grows it, hence the max.
  tmp+ n/KB  ooni* entries the run left in $TMPDIR (count / KB). Should be 0/0; anything else is a
             leak.
  FAIL xN    N runs exited non-zero; the last stderr line is printed below the row.

Comparing builds: the jvm row pays JVM startup and JIT warm-up on every invocation; the native row
is an ahead-of-time compiled binary with faster startup and lower memory. The first network run
after a native library update also writes ~56 MB to the native library cache.
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--build", choices=["jvm", "native", "both"], default="both")
    parser.add_argument("--runs", type=int, default=5, help="repetitions for local scenarios")
    parser.add_argument("--network-runs", type=int, default=2, help="repetitions for network scenarios")
    parser.add_argument("--urls", type=int, default=2, help="number of URLs for run-websites-N")
    parser.add_argument("--groups", nargs="+", choices=GROUPS, help="full group runs to include (default: all)")
    parser.add_argument("--no-groups", action="store_true", help="skip full group runs")
    parser.add_argument("--group-runs", type=int, default=1, help="repetitions for full group runs")
    parser.add_argument("--websites-max-runtime", type=int, default=90,
                        help="--max-runtime for run-websites, in seconds (0 = no limit; default 90)")
    parser.add_argument("--offline", action="store_true", help="skip geoip and run scenarios")
    parser.add_argument("--only", nargs="*", help="run only these scenario names")
    parser.add_argument("--json", help="write raw samples and summaries to this file")
    parser.add_argument("--keep-home", action="store_true", help="keep OONI_HOME dirs for inspection")
    parser.add_argument("--no-legend", action="store_true", help="don't print the column explainer")
    parser.add_argument("--legend", action="store_true", help="print the column explainer and exit")
    args = parser.parse_args()
    if args.legend:
        print(LEGEND.strip("\n"))
        return

    builds = ["jvm", "native"] if args.build == "both" else [args.build]
    for build in builds:
        if not os.access(BUILDS[build], os.X_OK):
            sys.exit(f"missing {build} build: {BUILDS[build]} (run ./gradlew :cliApp:installDist :cliApp:nativeCompile)")

    tmp = tempfile.gettempdir()
    report = {
        "host": {"platform": platform.platform(), "machine": platform.machine(), "cpus": os.cpu_count()},
        "builds": {},
    }
    print(f"host: {report['host']['platform']} ({report['host']['machine']}, {report['host']['cpus']} CPUs)")
    for build in builds:
        path = BUILDS[build]
        size_mb = (os.path.getsize(path) if build == "native" else dir_size_kb(os.path.dirname(os.path.dirname(path))) * 1024) / (1024 * 1024)
        label = "binary" if build == "native" else "distribution"
        print(f"{build}: {label} size {size_mb:.1f} MB ({path})")
        report["builds"][build] = {"size_mb": size_mb, "scenarios": {}}

    header = (
        f"\n{'build':<7}{'scenario':<20}{'runs':>4}{'wall s':>8}{'user':>7}{'sys':>6}{'cpu%':>6}"
        f"{'rss MB':>8}{'read MB':>9}{'write MB':>9}{'home+KB':>9}{'tmp+ n/KB':>10}"
    )
    print(header + "\n" + "-" * (len(header) - 1) + "   (medians; home+/tmp+ = max)")

    for build in builds:
        home = tempfile.mkdtemp(prefix=f"ooni-bench-{build}-")
        env = dict(os.environ, OONI_HOME=home)
        try:
            for name, argv, kind in scenarios(args):
                if args.only and name not in args.only:
                    continue
                runs = {"local": args.runs, "network": args.network_runs, "group": args.group_runs}[kind]
                samples = [run_once([BUILDS[build], *argv], env, tmp) for _ in range(runs)]
                summary = summarize(samples)
                report["builds"][build]["scenarios"][name] = {"argv": argv, "summary": summary, "samples": samples}
                print(fmt_row(build, name, summary, runs))
                if summary["failures"]:
                    print(f"    last stderr: {samples[-1]['stderr_tail'].strip().splitlines()[-1:]}")
            report["builds"][build]["home_total_kb"] = dir_size_kb(home)
            print(f"{build}: OONI_HOME total {dir_size_kb(home):.1f} KB at end")
        finally:
            if args.keep_home:
                print(f"{build}: kept OONI_HOME {home}")
            else:
                shutil.rmtree(home, ignore_errors=True)

    if not args.no_legend:
        print(LEGEND.rstrip("\n"))

    leftovers = {k: v for k, v in tmp_snapshot(tmp).items() if not k.startswith("ooni-bench-")}
    if leftovers:
        kinds = {}
        for name in leftovers:
            kind = name.rstrip("0123456789")
            kinds[kind] = kinds.get(kind, 0) + 1
        print(f"\n{tmp} holds {len(leftovers)} ooni* entries ({sum(leftovers.values()):.0f} KB), "
              f"including earlier runs: " + ", ".join(f"{k}* x{n}" for k, n in sorted(kinds.items())))

    if args.json:
        with open(args.json, "w") as f:
            json.dump(report, f, indent=2)
        print(f"wrote {args.json}")


if __name__ == "__main__":
    main()
