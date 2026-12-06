#!/usr/bin/env python3
"""
Checks the licence texts the Android app shows (part B of
app/src/main/res/raw/third_party_licenses.txt) against their record
(scripts/licence-texts.lock) and against the notices that refer to them
(part A of the same file). Run by .github/workflows/reproducible-apk.yml
before every build; run it by hand any time.

Offline, it checks that:
  - every "B.n" that part A names is a text of part B, and every text of
    part B is named by part A or by another text;
  - every text has its line in "Sources of the texts above", and every
    GitHub source there is pinned to a commit;
  - every text is the one the lock records (SHA-256 of the text with its line
    endings made LF and trailing spaces removed);
  - B.8 is byte for byte LICENSE and NOTICE of app/src/main/cpp/wfas3/core.

With --online it also reads every GitHub source at its pinned commit: the
text must be that file (for a source marked "(HTML tags removed)", the same
words once the tags are removed).

--write-lock records the current texts in the lock, after the other checks
pass: run it when a text changes on purpose, read the diff and commit it.

Exit status 0 when everything agrees, 1 otherwise. Not legal advice.
"""

import argparse
import hashlib
import html
import os
import re
import sys
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
NOTICES = os.path.join(ROOT, "app", "src", "main", "res", "raw", "third_party_licenses.txt")
LOCK = os.path.join(ROOT, "scripts", "licence-texts.lock")
CORE = os.path.join(ROOT, "app", "src", "main", "cpp", "wfas3", "core")

problems = []


def problem(message):
    problems.append(message)
    print("FAIL  " + message)


def ok(message):
    print("ok    " + message)


def normalise(text):
    """Line endings made LF, trailing spaces and the blank lines around removed."""
    lines = [line.rstrip() for line in text.replace("\r\n", "\n").replace("\r", "\n").split("\n")]
    return "\n".join(lines).strip("\n")


def words(text):
    return " ".join(text.split())


def sha256(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def parse():
    """(part A, {id: (title, text)}, {id: source line})."""
    with open(NOTICES, encoding="utf-8") as f:
        lines = f.read().split("\n")
    start_b = next(i for i, l in enumerate(lines) if l.startswith("PART B"))
    start_src = next(i for i, l in enumerate(lines) if l.strip() == "Sources of the texts above")
    heads = [
        i for i in range(start_b, start_src)
        if re.match(r"^B\.\d+ ", lines[i]) and i + 1 < len(lines) and re.fullmatch(r"-+", lines[i + 1])
    ]
    texts = {}
    for n, i in enumerate(heads):
        end = heads[n + 1] if n + 1 < len(heads) else start_src
        key = lines[i].split()[0]
        texts[key] = (lines[i][len(key) + 1:], normalise("\n".join(lines[i + 2:end])))
    sources = {}
    for line in lines[start_src + 2:]:
        m = re.match(r"^(B\.\d+) (.+)$", line)
        if m:
            sources[m.group(1)] = m.group(2)
    return "\n".join(lines[:start_b]), texts, sources


def github(source):
    """(repository, commit, path, html) of a GitHub source line, or None."""
    m = re.match(r"^(https://github\.com/\S+)\s+\S+\s+commit ([0-9a-f]{40})\s+(\S+)(.*)$", source)
    if not m:
        return None
    return m.group(1), m.group(2), m.group(3), "HTML tags removed" in m.group(4)


def raw(repository, commit, path):
    url = repository.replace("https://github.com/", "https://raw.githubusercontent.com/") + "/%s/%s" % (commit, path)
    request = urllib.request.Request(url, headers={"User-Agent": "wfas-android-licence-texts"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read().decode("utf-8")


def read_lock():
    out = {}
    if not os.path.isfile(LOCK):
        return out
    with open(LOCK, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line and not line.startswith("#"):
                key, digest = line.split()
                out[key] = digest
    return out


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--online", action="store_true", help="also compare with the upstream files")
    parser.add_argument("--write-lock", action="store_true", help="record the current texts in the lock")
    args = parser.parse_args()

    part_a, texts, sources = parse()

    referenced = set(re.findall(r"\bB\.\d+\b", part_a))
    for t in texts.values():
        referenced |= set(re.findall(r"\bB\.\d+\b", t[0] + "\n" + t[1]))
    for key in sorted(referenced - set(texts)):
        problem("%s is named, but part B has no such text" % key)
    for key in sorted(set(texts) - referenced):
        problem("%s (%s) is in part B, but nothing names it" % (key, texts[key][0]))

    for key in sorted(texts):
        source = sources.get(key)
        if source is None:
            problem("%s has no line in 'Sources of the texts above'" % key)
        elif source.startswith("https://github.com/") and github(source) is None:
            problem("%s: its GitHub source is not pinned to a commit: %s" % (key, source))
    for key in sorted(set(sources) - set(texts)):
        problem("'Sources of the texts above' lists %s, which part B does not have" % key)

    if "B.8" in texts:
        with open(os.path.join(CORE, "LICENSE"), encoding="utf-8") as f:
            core = f.read()
        with open(os.path.join(CORE, "NOTICE"), encoding="utf-8") as f:
            core = normalise(core) + "\n\n" + normalise(f.read())
        if texts["B.8"][1] != core:
            problem("B.8 is not LICENSE and NOTICE of app/src/main/cpp/wfas3/core")
        else:
            ok("B.8 is LICENSE and NOTICE of the WFAS v3 core")

    if args.online:
        for key in sorted(texts):
            g = github(sources.get(key, ""))
            if not g:
                continue
            repository, commit, path, is_html = g
            try:
                upstream = raw(repository, commit, path)
            except Exception as error:  # noqa: BLE001 - any failure is reported
                problem("%s: cannot read %s at %s: %s" % (key, path, commit[:12], error))
                continue
            if is_html:
                same = words(texts[key][1]) == words(html.unescape(re.sub(r"<[^>]+>", "", upstream)))
            else:
                same = texts[key][1] == normalise(upstream)
            if same:
                ok("%s is %s at %s" % (key, path, commit[:12]))
            else:
                problem("%s is not %s of %s at commit %s" % (key, path, repository, commit[:12]))

    lock = read_lock()
    if args.write_lock:
        if problems:
            print("\nNot writing the lock: %d problem(s)." % len(problems))
            sys.exit(1)
        with open(LOCK, encoding="utf-8") as f:
            header = [l.rstrip("\n") for l in f if l.startswith("#")] if os.path.isfile(LOCK) else []
        with open(LOCK, "w", encoding="utf-8") as f:
            f.write("\n".join(header) + "\n" + "".join("%-5s %s\n" % (k, sha256(texts[k][1])) for k in sorted(texts, key=lambda k: int(k[2:]))))
        print("\nWrote %s: read the diff and commit it." % os.path.relpath(LOCK, ROOT))
        return
    for key in sorted(texts, key=lambda k: int(k[2:])):
        if key not in lock:
            problem("%s is not recorded in scripts/licence-texts.lock" % key)
        elif lock[key] != sha256(texts[key][1]):
            problem("%s is not the text scripts/licence-texts.lock records" % key)
    for key in sorted(set(lock) - set(texts)):
        problem("scripts/licence-texts.lock records %s, which part B does not have" % key)

    if problems:
        print("\n%d problem(s)." % len(problems))
        sys.exit(1)
    print("\nEvery licence text agrees (%d texts)." % len(texts))


if __name__ == "__main__":
    main()
