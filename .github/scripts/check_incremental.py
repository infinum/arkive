#!/usr/bin/env python3
"""Proves incremental recording end to end on :sample: unchanged runs keep everything, a
composable edit re-records only what uses it and matches a full recording, which a new overload
in that file forces, and a change in a project dependency records everything. Run from the repo
root after generateWebShowcase."""
import hashlib
import pathlib
import subprocess
import sys

SAMPLES = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "samples").resolve()
TASK = ":sample:generateShowcaseUatDebug"
IMAGES = SAMPLES / "sample/build/generated/arkive/showcase/images"
AVATARS = SAMPLES / "sample/src/main/java/com/infinum/arkive/sample/components/Avatars.kt"
LIB_COLORS = SAMPLES / "sampleLib/src/main/res/values/colors.xml"
LOG_PREFIX = "Arkive: incremental recording"


def fail(message):
    print(f"FAIL: {message}")
    sys.exit(1)


def record(*tasks):
    result = subprocess.run(
        ["./gradlew", *tasks], cwd=SAMPLES, text=True,
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    decisions = [line for line in result.stdout.splitlines() if line.startswith(LOG_PREFIX)]
    if result.returncode != 0 or len(decisions) != 1:
        print(result.stdout)
        fail(f"{' '.join(tasks)}: exit {result.returncode}, {len(decisions)} decision line(s)")
    print(decisions[0])
    return decisions[0]


def expect(decision, text):
    if text not in decision:
        fail(f"expected '{text}'")


def images():
    return {path.name: hashlib.sha256(path.read_bytes()).hexdigest() for path in IMAGES.glob("*.png")}


def edit(path, old, new):
    text = path.read_text()
    if text.count(old) != 1:
        fail(f"'{old}' is not in {path} exactly once")
    path.write_text(text.replace(old, new))


def main():
    full = images()
    if not full:
        fail(f"no images in {IMAGES}; run generateWebShowcase first")

    for _ in range(2):
        expect(record(TASK), "component(s) kept")
        if images() != full:
            fail("an unchanged run changed images")

    edit(AVATARS, "width = 1.dp", "width = 3.dp")
    expect(record(TASK), "component(s) kept")
    incremental = images()
    changed = sorted(name for name, digest in incremental.items() if full.get(name) != digest)
    if not changed or len(changed) == len(full):
        fail(f"the Avatars.kt edit changed {len(changed)} of {len(full)} images")
    print(f"{len(changed)} of {len(full)} images re-recorded")

    edit(
        AVATARS,
        "@Composable\nfun AvatarStack(",
        "@Composable\nfun Avatar(initials: Char, modifier: Modifier = Modifier) {\n"
        "    Avatar(initials.toString(), modifier)\n}\n\n@Composable\nfun AvatarStack(",
    )
    expect(record(TASK), "re-recording everything (src/main/java/com/infinum/arkive/sample/components/Avatars.kt changed)")
    recorded = images()
    mismatched = sorted(name for name in recorded.keys() | incremental.keys() if recorded.get(name) != incremental.get(name))
    if mismatched:
        fail(f"incremental recording differs from a full recording: {mismatched[:5]}")

    edit(LIB_COLORS, "#FFD84315", "#FF1565C0")
    expect(record(TASK), "re-recording everything (project::sampleLib/src/main/res/values/colors.xml changed)")
    print("OK: incremental recording")


originals = {path: path.read_bytes() for path in (AVATARS, LIB_COLORS)}
try:
    main()
finally:
    for path, content in originals.items():
        path.write_bytes(content)
