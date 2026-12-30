"""Puts what went wrong in a build on its run page (the logs themselves need a sign-in)."""
import pathlib, re
def esc(t):
    return t.replace("%", "%25").replace("\r", "").replace("\n", "%0A")
shown, places = 0, []
for name in ("horizon-build.log", "horizon-tests.log"):
    p = pathlib.Path(name)
    if not p.exists():
        continue
    lines = p.read_text(errors="replace").splitlines()
    for i, line in enumerate(lines):
        m = re.search(r"([\w/.-]+\.(?:java|kt|xml)):(\d+): error: ", line)
        if m:
            places.append(m.group(1).split("/java/")[-1] + ":" + m.group(2))
        if (m or re.search(r"^e: | FAILED$|^FAILURE: |AAPT: error", line)) and shown < 9:
            print(f"::error title={name}::" + esc("\n".join(lines[i:i + 5])))
            shown += 1
if places:
    print("::error title=All compile errors (" + str(len(places)) + ")::" + esc("\n".join(places)))
