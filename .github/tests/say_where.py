"""Runs beside the tests: python3 say_where.py MINUTES LOG

When they are still going after so many minutes, it puts where they stand on the run page (the logs
need a sign-in) and ends them. A test that never ends would otherwise hold the build until its time
is up, and say nothing about it."""
import os, pathlib, re, signal, subprocess, sys, time

HOME = os.environ.get("JAVA_HOME", "") + "/bin/"


def tell(title, text):
    # (the run page keeps the first 4096 letters of each, and ten of them for a step)
    text = text[:4090].replace("%", "%25").replace("\r", "").replace("\n", "%0A")
    print(f"::error title={title}::{text}", flush=True)


def short(block, most=60):
    """A thread's stack without the machinery every call goes through in these tests."""
    head, *rest = block.splitlines()
    kept = [re.sub(r"\s*#\d+.*", "", head)]
    for line in rest:
        if re.search(r"LambdaForm|DirectMethodHandle|Invokers|jdk\.internal\.reflect|java\.lang\.reflect"
                     r"|\(\w+\.java\)$|Locked ownable|- None$|org\.gradle|jdk\.proxy", line):
            continue
        line = re.sub(r"java\.base@[\d.]+/", "", line.strip())
        line = re.sub(r"\.\$\$robo\$\$\w+?\$(\w+)\(", r".\1(", line)
        kept.append(line.replace("at ", "  ", 1) if line.startswith("at ") else "  " + line)
    return "\n".join(kept[:most])


def ask(*command, wait=60):
    try:
        done = subprocess.run(command, capture_output=True, text=True, errors="replace", timeout=wait)
        return done.stdout + done.stderr
    except (OSError, subprocess.TimeoutExpired) as e:
        return f"{command[0]}: {e}\n"


def threads(dump):
    """What each thread is doing, by its name and number: how long it has run (ms) and its stack."""
    found = {}
    for block in re.split(r'\n\n(?=")', dump):
        m = re.match(r'\s*"(.+?)" (#\d+)?', block)
        if m:
            cpu = re.search(r"cpu=([\d.]+)ms", block)
            found[" ".join(x for x in m.groups() if x)] = (float(cpu.group(1)) if cpu else 0.0, block.strip())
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
        def idle(n):
            return "ThreadPoolExecutor.getTask" in now[n][1]

        # The tests run on "SDK 33 Main Thread"; there is one for each way they are set up
        for n in [n for n in now if re.search(r"Main Thread|Test Thread|DestroyJavaVM|Shutdown", n) and not idle(n)][:3]:
            tell("Where the tests stand: " + n, short(now[n][1]))
        for n in busy[:2]:
            if now[n][0] - before.get(n, (now[n][0], ""))[0] > 1000 and "Thread.State" in now[n][1]:
                tell("Busy all the time: " + n, short(now[n][1]))
        others = []
        for n in now:
            ours = [line for line in short(now[n][1], 200).splitlines()[1:] if re.search(r"com\.limelight|org\.robolectric|android\.", line)]
            if ours and not re.search(r"Main Thread|Test worker", n):
                others.append(n + ": " + " < ".join(line.strip() for line in ours[:3]))
        if others:
            tell("The app's other threads", "\n".join(others))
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
