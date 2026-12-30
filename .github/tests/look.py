"""Puts the pictures LookShots drew on the commit: a neutral check each, the picture as text in it."""
import base64
import io
import json
import os
import pathlib
import subprocess
import sys

from PIL import Image

LIMIT = 65000  # what a check may say


def put(name, title, text):
    body = {"name": "look/" + name, "head_sha": os.environ["GITHUB_SHA"], "status": "completed",
            "conclusion": "neutral", "output": {"title": title, "summary": "A screen, drawn by the app's own code.",
                                                "text": text}}
    done = subprocess.run(["gh", "api", "-X", "POST", "repos/" + os.environ["GITHUB_REPOSITORY"] + "/check-runs",
                           "--input", "-"], input=json.dumps(body), text=True, capture_output=True)
    print(name, title, "ok" if done.returncode == 0 else done.stderr[:400])


where = pathlib.Path(sys.argv[1])
for p in sorted(where.glob("*.txt")):
    put(p.stem, "failed", p.read_text(errors="replace")[:LIMIT])
for p in sorted(where.glob("*.png")):
    picture = Image.open(p).convert("RGB")
    picture.thumbnail((1280, 720), Image.LANCZOS)
    for quality in (80, 68, 56, 44, 32, 20):
        out = io.BytesIO()
        picture.save(out, "WEBP", quality=quality, method=6)
        text = base64.b64encode(out.getvalue()).decode()
        if len(text) <= LIMIT:
            break
    put(p.stem, "webp q%d %dx%d" % (quality, *picture.size), text)
print(len(list(where.glob("*.png"))), "pictures")
