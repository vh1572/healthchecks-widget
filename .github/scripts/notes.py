"""Generate Google Play's en-US release notes from the checked-out history."""

import os
from pathlib import Path
import subprocess


def git(*args):
    return subprocess.run(
        ["git", *args], capture_output=True, text=True, check=True
    ).stdout.strip()


base = os.environ.get("BEFORE")
if os.environ["GITHUB_REF_TYPE"] == "tag":
    # Exclude the current tag, including other aliases of HEAD.
    try:
        base = git("describe", "--tags", "--match", "v*", "--abbrev=0", "HEAD^")
    except subprocess.CalledProcessError:
        base = None
elif not base or subprocess.call(
    ["git", "cat-file", "-e", base], stderr=subprocess.DEVNULL
):
    base = None

revision = f"{base}..HEAD" if base else "HEAD"
subjects = git("log", "--no-merges", "-20", "--format=%s", revision)
notes = "\n".join(f"• {line}" for line in subjects.splitlines())
notes = notes or "Maintenance update"
if len(notes) > 500:
    notes = notes[:499].rstrip() + "…"

directory = Path("notes")
directory.mkdir()
(directory / "whatsnew-en-US").write_text(notes, encoding="utf-8")
