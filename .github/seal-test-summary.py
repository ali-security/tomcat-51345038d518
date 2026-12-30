#!/usr/bin/env python3
"""Summarises Ant JUnit plain-formatter reports (output/build/logs/TEST-*.txt).

Usage: seal-test-summary.py <logs-dir> <label>

Prints, in this order so the totals are the last lines of the job log:
  1. the full report of every suite with a failure or error,
  2. one line per skip reason naming every skipped test (the reason is the
     JUnit message, else the @Ignore / Assume line from the test source),
  3. TOTAL line: suites, tests run, passed, failures, errors, skipped.
"""
import glob
import os
import re
import sys

RUN_RE = re.compile(r"Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+)")
CASE_RE = re.compile(r"^Testcase: (\S+)")


def source_for(suite):
    path = os.path.join("test", suite.replace(".", "/") + ".java")
    if os.path.exists(path):
        with open(path, encoding="utf-8", errors="replace") as fh:
            return fh.read().splitlines()
    return []


def comment_before(lines, idx):
    """Text of the comment block just above line idx (for a bare @Ignore)."""
    j = idx - 1
    while j >= 0 and lines[j].strip().startswith("@"):
        j -= 1
    text = []
    while j >= 0:
        t = lines[j].strip()
        if not (t.startswith("*") or t.startswith("/*") or t.startswith("//")):
            break
        t = t.lstrip("/*").rstrip("*/").strip()
        if t:
            text.insert(0, t)
        if lines[j].strip().startswith("/*") or lines[j].strip().startswith("//") and not text[1:]:
            if lines[j].strip().startswith("/*"):
                break
        j -= 1
    reason = " ".join(text)
    return (reason[:200] + "...") if len(reason) > 200 else reason


def reason_from_source(suite, method):
    lines = source_for(suite)
    if not lines:
        return None
    # Class-level @Ignore
    for i, line in enumerate(lines):
        if re.match(r"\s*public\s+(final\s+)?class\s", line):
            for j in range(max(0, i - 4), i):
                m = re.search(r"@Ignore(\(\s*\"(.*)\"\s*\))?(\s*//\s*(.*))?", lines[j])
                if m:
                    return "class @Ignore " + (m.group(2) or m.group(4) or comment_before(lines, j))
            break
    name = method.split("[")[0]
    for i, line in enumerate(lines):
        if re.search(r"\bvoid\s+" + re.escape(name) + r"\s*\(", line):
            for j in range(max(0, i - 4), i):
                m = re.search(r"@Ignore(\(\s*\"(.*)\"\s*\))?(\s*//\s*(.*))?", lines[j])
                if m:
                    return "@Ignore " + (m.group(2) or m.group(4) or comment_before(lines, j)).strip()
            depth = 0
            for body in lines[i:i + 60]:
                if "Assume." in body or "assume" in body.split("(")[0]:
                    return body.strip()
                depth += body.count("{") - body.count("}")
                if depth <= 0 and "}" in body and body is not lines[i]:
                    break
            break
    return None


def main():
    logs, label = sys.argv[1], sys.argv[2]
    files = sorted(glob.glob(os.path.join(logs, "TEST-*.txt")))
    suites = run = fail = err = skip = 0
    failed_files = []
    skips = {}
    for path in files:
        with open(path, encoding="utf-8", errors="replace") as fh:
            text = fh.read()
        m = RUN_RE.search(text)
        if not m:
            failed_files.append(path)
            continue
        suites += 1
        r, f, e, s = (int(x) for x in m.groups())
        run += r
        fail += f
        err += e
        skip += s
        if f or e:
            failed_files.append(path)
        if s:
            suite = os.path.basename(path)[len("TEST-"):].split(".")
            # TEST-<fqcn>.<EXT>.txt
            suite = ".".join(suite[:-2])
            lines = text.splitlines()
            status = {}
            for i, line in enumerate(lines):
                cm = CASE_RE.match(line)
                if not cm:
                    continue
                nxt = lines[i + 1].strip() if i + 1 < len(lines) else ""
                # Ant's plain formatter writes "\tSKIPPED" or "\tSKIPPED: <message>"
                # (the @Ignore value or the Assume message).
                if nxt == "SKIPPED" or nxt.startswith("SKIPPED:"):
                    msg = nxt[len("SKIPPED"):].lstrip(":").strip()
                    status[cm.group(1)] = msg
            if not status:
                status[suite.split(".")[-1]] = ""
            for method, msg in status.items():
                reason = msg if msg and not msg.startswith("got:") else None
                reason = reason or reason_from_source(suite, method) or msg or "skipped (no reason recorded)"
                skips.setdefault(reason, []).append(suite.split(".")[-1] + "." + method)

    for path in failed_files:
        print("=" * 30 + " FAILED: " + os.path.basename(path))
        with open(path, encoding="utf-8", errors="replace") as fh:
            print(fh.read())
    if skips:
        print("Skipped tests by reason [%s]:" % label)
        for reason, tests in sorted(skips.items(), key=lambda kv: -len(kv[1])):
            print("SKIP-REASON (%d) %s: %s" % (len(tests), reason, ", ".join(sorted(tests))))
    passed = run - fail - err - skip
    print("TOTAL [%s] suites=%d tests=%d passed=%d failures=%d errors=%d skipped=%d"
          % (label, suites, run, passed, fail, err, skip))


if __name__ == "__main__":
    main()
