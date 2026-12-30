#!/usr/bin/env python3
"""Selects the test classes one seal-build.yml test job runs.

Usage: seal-select-tests.py <shard> [<test-filter>]

Prints a comma-separated list of test source paths (relative to test/) for
Ant's test.name property, or nothing when the job has no class to run.

The connector suites are split into shards so each GitHub job stays short.
Every test/**/Test*.java file belongs to exactly one shard: the rules are
matched in order and the last shard ("other") takes everything left, so the
union of the shards is the project's full default test.name (**/Test*.java).
build.xml's own <exclude> rules (Tester*, *Performance, ...) still apply.

The "jre" shard is the JRE-version suite run on newer JDKs.

A non-empty test-filter (space-separated class names) turns each name into
the pattern **/<Name>.java (joined with commas); a job keeps the names whose
test source file lies in its shard, and prints nothing when none does.
"""
import fnmatch
import os
import sys

SHARDS = [
    ("catalina-a", ("org/apache/catalina/core/", "org/apache/catalina/connector/",
                    "org/apache/catalina/nonblocking/", "org/apache/catalina/authenticator/",
                    "org/apache/catalina/startup/")),
    ("catalina-b", ("org/apache/catalina/",)),
    ("coyote", ("org/apache/coyote/",)),
    ("websocket", ("org/apache/tomcat/websocket/",)),
    ("tomcat", ("org/apache/tomcat/",)),
    ("other", ("",)),
]

JRE_PATTERNS = (
    "org/apache/tomcat/util/compat/Test*.java",
    "org/apache/catalina/webresources/Test*.java",
    "org/apache/tomcat/util/net/Test*Endpoint*.java",
)


def all_tests():
    out = []
    for root, _dirs, files in os.walk("test"):
        for f in files:
            if f.startswith("Test") and f.endswith(".java"):
                out.append(os.path.relpath(os.path.join(root, f), "test").replace(os.sep, "/"))
    return sorted(out)


def shard_of(path):
    for name, prefixes in SHARDS:
        if any(path.startswith(p) for p in prefixes):
            return name
    raise AssertionError(path)


def main():
    shard = sys.argv[1]
    flt = sys.argv[2].split() if len(sys.argv) > 2 else []
    tests = all_tests()
    if shard == "jre":
        selected = [t for t in tests if any(fnmatch.fnmatch(t, p) for p in JRE_PATTERNS)]
    else:
        if shard not in dict(SHARDS):
            sys.exit("unknown shard " + shard)
        selected = [t for t in tests if shard_of(t) == shard]
    if flt:
        # Each class name becomes the Ant pattern **/<Name>.java; a job keeps
        # only the names that have a test source file in its own shard.
        names = sorted(set(n.split("#")[0] for n in flt))
        names = [n for n in names
                 if any(os.path.basename(t) == n + ".java" for t in selected)]
        sys.stderr.write("shard %s: test filter %s -> %d class(es) in this shard\n"
                         % (shard, " ".join(flt), len(names)))
        print(",".join("**/%s.java" % n for n in names))
        return
    sys.stderr.write("shard %s: %d test source files selected\n" % (shard, len(selected)))
    print(",".join(selected))


if __name__ == "__main__":
    main()
