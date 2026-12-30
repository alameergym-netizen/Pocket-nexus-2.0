"""Runs beside the tests: python3 say_where.py MINUTES LOG

When they are still going after so many minutes, it puts where they stand on the run page (the logs
need a sign-in) and ends them. A test that never ends would otherwise hold the build until its time
is up, and say nothing about it."""
import os, pathlib, re, signal, subprocess, sys, time

HOME = os.environ.get("JAVA_HOME", "") + "/bin/"


def tell(title, text):
    text = text[:60000].replace("%", "%25").replace("\r", "").replace("\n", "%0A")
    print(f"::error title={title}::{text}", flush=True)


def ask(*command, wait=60):
    try:
        done = subprocess.run(command, capture_output=True, text=True, errors="replace", timeout=wait)
        return done.stdout + done.stderr
    except (OSError, subprocess.TimeoutExpired) as e:
        return f"{command[0]}: {e}\n"


def threads(dump):
    """What each thread is doing, by its name: how long it has run (ms) and its stack."""
    found = {}
    for block in dump.split("\n\n"):
        m = re.match(r'\s*"(.+?)" ', block)
        if m:
            cpu = re.search(r"cpu=([\d.]+)ms", block)
            found[m.group(1)] = (float(cpu.group(1)) if cpu else 0.0, block.strip())
    return found


def main():
    minutes, log = float(sys.argv[1]), pathlib.Path(sys.argv[2])
    time.sleep(minutes * 60)
    workers = ask("pgrep", "-f", "GradleWorkerMain").split()
    lines = log.read_text(errors="replace").splitlines() if log.exists() else []
    tell(f"The tests did not end in {minutes:g} minutes", f"{len(workers)} of them running. The log's last lines:\n"
         + "\n".join(line[:200] for line in lines[-14:]))
    for pid in workers:
        first = ask(HOME + "jstack", "-l", pid)
        time.sleep(5)
        dump = ask(HOME + "jstack", "-l", pid)
        if "java.lang.Thread.State" not in dump:
            # (it doesn't answer any more, as on its way out: looked at from outside)
            dump = first + dump + ask("sudo", HOME + "jhsdb", "jstack", "--mixed", "--pid", pid, wait=150)
            tell("Seen from outside", dump)
        before, now = threads(first), threads(dump)
        busy = sorted(now, key=lambda n: before.get(n, (0, ""))[0] - now[n][0])
        tell("How busy its threads are", ask("ps", "-o", "etime,time,rss,nlwp", "-p", pid)
             + ask(HOME + "jstat", "-gcutil", pid, "1000", "3")
             + "\n".join(f"{now[n][0] - before.get(n, (now[n][0], ''))[0]:8.0f} ms in 5 s  {n}" for n in busy[:12]))
        main_ones = [n for n in now if re.search(r"Main Thread|Test Thread|Test worker|DestroyJavaVM|Shutdown|Thread-\d+$", n)]
        ours = [n for n in now if n not in main_ones and re.search(r"com\.limelight|org\.robolectric", now[n][1])]
        tell("Where the tests stand", "\n\n".join("\n".join(now[n][1].splitlines()[:70]) for n in main_ones))
        if ours:
            tell("The app's other threads", "\n\n".join("\n".join(now[n][1].splitlines()[:26]) for n in ours[:24]))
        if "deadlock" in dump:
            tell("Deadlock", dump[dump.index("deadlock") - 40:])
    for sign in (signal.SIGTERM, signal.SIGKILL):
        for pid in workers:
            try:
                os.kill(int(pid), sign)
            except OSError:
                pass
        time.sleep(15)


main()
