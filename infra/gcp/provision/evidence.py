"""Raw evidence of finished runs in Cloud Storage (decision 120). On the VM only, called by kronosctl, never as root.

Only records.txt and audit.json: nothing changes them after a run, and only the download of the evidence reads them.
    archive      copies them, checks the copy, and with the mode move removes them from the disk a day later
    fetch        brings back what the portal asks for
    state        counts, compared with the bucket
    status-line  the same in one line, from the disk alone
    settled      exit code 0 when every file is on the disk for good
Modes: disk (no Cloud Storage), copy (everything stays on the disk too), move (the disk keeps the files for a day).

A benchmark always comes first. The locks of the worker are read in /proc/locks and never taken: k6 would fail if its lock
were taken for a moment. Whenever something is in doubt, the files stay on the disk. Nothing printed here is evidence.
"""
import contextlib
import datetime
import fcntl
import hashlib
import json
import os
import re
import shutil
import signal
import stat
import subprocess
import sys
import tempfile
import time
import zipfile
import zlib

RUN = re.compile(r"\d{8}-\d{6}-[0-9a-f]{6}")
NAMES = ("audit.json", "records.txt")
KEPT = datetime.timedelta(hours=24)   # how long move leaves files on the disk after a copy and after a download
RETRY = datetime.timedelta(hours=6)   # when a copy that failed because of this one run is tried again
FORGOTTEN = 600                       # seconds after which nobody waits for a request any more: the portal renews it
TRANSFER = 600                        # seconds that one call of gcloud may take
SPARE = 1 << 30                       # bytes that stay free on the disk
TIME = "%Y-%m-%dT%H:%M:%S.%fZ"

command, data, mode, bucket = sys.argv[1:]
prefix = "gs://%s/raw-evidence/" % bucket
private = ""                          # a folder that no container sees
ending = False


class Interrupted(Exception):
    """A benchmark needs the machine, or the service ends. Nothing is half done, and the next start goes on."""


class Problem(Exception):
    """One run is not as it has to be, in a sentence that the portal may show. Its files stay where they are."""


class Unavailable(Exception):
    """Cloud Storage does not answer as expected, so nothing is known about any run. The text is for administrators."""


# --- Files of Kronos ------------------------------------------------------------------------------------------------------

def at(*path):
    return os.path.join(data, *path)


def names(*path):
    try:
        return sorted(os.listdir(at(*path)))
    except FileNotFoundError:
        return []


def read(*path):
    """A JSON file, or None without one. One that cannot be read is an error, never a reason to go on."""
    try:
        with open(at(*path), encoding="utf-8") as file:
            return json.load(file)
    except FileNotFoundError:
        return None


def is_file(path):
    """An ordinary file, and no link."""
    try:
        return stat.S_ISREG(os.lstat(path).st_mode)
    except (FileNotFoundError, NotADirectoryError):
        return False


def is_folder(path):
    try:
        return stat.S_ISDIR(os.lstat(path).st_mode)
    except (FileNotFoundError, NotADirectoryError):
        return False


def sync(folder):
    handle = os.open(folder, os.O_RDONLY | os.O_DIRECTORY)
    try:
        os.fsync(handle)
    finally:
        os.close(handle)


def now():
    return datetime.datetime.now(datetime.timezone.utc)


def moment(text):
    return datetime.datetime.strptime(text, TIME).replace(tzinfo=datetime.timezone.utc)


# --- What Kronos is doing. Only looked at ---------------------------------------------------------------------------------

def load_runs():
    try:
        inode = str(os.stat(at("state", "load.lock")).st_ino)
    except FileNotFoundError:
        return False
    with open("/proc/locks", encoding="ascii") as locks:
        return any(line.replace("-> ", "").split()[5].split(":")[2] == inode for line in locks)


def busy():
    """A benchmark or a cleanup waits or runs, or somebody has paused Kronos, for example for a snapshot."""
    return bool(names("requests")) or os.path.exists(at("state", "active-run.json")) \
        or os.path.exists(at("state", "maintenance.json")) or load_runs()


def deleted(run):
    return bool((read("owners", "runs", run + ".json") or {}).get("deletedAt"))


def finished(run):
    return (read("runs", run, "status.json") or {}).get("state") == "FINISHED" and is_file(at("runs", run, "result.json"))


# --- Raw files and the notes about their copies ---------------------------------------------------------------------------

def raw_files(run):
    """The raw files on the disk, as paths inside the folder of the run."""
    folder = at("runs", run, "executions")
    found = []
    if not is_folder(at("runs", run)) or not is_folder(folder):
        return found
    for execution in sorted(os.listdir(folder)):
        for name in NAMES if is_folder(os.path.join(folder, execution)) else ():
            path = os.path.join(folder, execution, name)
            if is_file(path):
                found.append("executions/%s/%s" % (execution, name))
            elif os.path.lexists(path):
                raise Problem("executions/%s/%s is no ordinary file." % (execution, name))
    return found


def raw(run, path):
    return open(os.open(at("runs", run, path), os.O_RDONLY | os.O_NOFOLLOW), "rb")


def stream(source, target, stop):
    """Copies one open file to another, or only reads it. Returns its size and SHA-256."""
    size, digest = 0, hashlib.sha256()
    while block := source.read(1 << 20):
        if stop():
            raise Interrupted
        size += len(block)
        digest.update(block)
        if target:
            target.write(block)
    return {"size": size, "sha256": digest.hexdigest()}


def same(found, file):
    return found["size"] == file["size"] and found["sha256"] == file["sha256"]


def missing(run, note):
    return [file for file in note["files"] if not is_file(at("runs", run, file["path"]))]


def note_of(run):
    return read("evidence", "archived", run + ".json")


def noted():
    return [name[:-5] for name in names("evidence", "archived") if name.endswith(".json") and RUN.fullmatch(name[:-5])]


def write(run, note):
    """Safely on the disk before anything relies on it."""
    folder = at("evidence", "archived")
    new = os.path.join(folder, run + ".new")
    with open(new, "w", encoding="utf-8") as file:
        json.dump(note, file, indent=2)
        file.flush()
        os.fsync(file.fileno())
    os.replace(new, os.path.join(folder, run + ".json"))
    sync(folder)


def kept():
    """Until when files that are on the disk now stay there. None: for good."""
    return (now() + KEPT).strftime(TIME) if mode == "move" else None


def failed(run, note, problem):
    say("%s: %s" % (run, problem))
    write(run, dict(note or {"generation": None, "files": [], "keptUntil": None},
                    problem=str(problem), problemAt=now().strftime(TIME)))


def say(text):
    print("kronosctl: " + text, flush=True)


# --- Cloud Storage --------------------------------------------------------------------------------------------------------

def gcloud(stop, *arguments):
    """One call of gcloud, ended as soon as stop says so. It keeps its settings and its token in the private folder: portal and
    runner have the same user as this process, so neither may ever be on the data disk."""
    environment = dict(os.environ, HOME=private, CLOUDSDK_CONFIG=os.path.join(private, "gcloud"),
                       CLOUDSDK_CORE_DISABLE_PROMPTS="1", CLOUDSDK_CORE_DISABLE_USAGE_REPORTING="1",
                       CLOUDSDK_COMPONENT_MANAGER_DISABLE_UPDATE_CHECK="1", CLOUDSDK_STORAGE_PROCESS_COUNT="1",
                       CLOUDSDK_STORAGE_THREAD_COUNT="1", CLOUDSDK_STORAGE_PARALLEL_COMPOSITE_UPLOAD_ENABLED="false")
    with tempfile.TemporaryFile(dir=private) as output, tempfile.TemporaryFile(dir=private) as errors:
        process = subprocess.Popen(["gcloud", "storage", *arguments], env=environment, stdin=subprocess.DEVNULL,
                                   stdout=output, stderr=errors, start_new_session=True)
        end = time.monotonic() + TRANSFER
        try:
            while process.returncode is None:
                with contextlib.suppress(subprocess.TimeoutExpired):
                    process.wait(timeout=0.2)
                    break
                if stop():
                    raise Interrupted
                if time.monotonic() > end:
                    raise Unavailable("no answer within %d minutes" % (TRANSFER // 60))
        finally:
            end_group(process)
        output.seek(0)
        errors.seek(0)
        return process.returncode, output.read().decode(), errors.read().decode(errors="replace").strip()[-500:]


def end_group(process):
    for number in (signal.SIGTERM, signal.SIGKILL):
        if process.poll() is None:
            with contextlib.suppress(ProcessLookupError):
                os.killpg(process.pid, number)
            with contextlib.suppress(subprocess.TimeoutExpired):
                process.wait(timeout=2)


def listed(stop, what="*"):
    """Run ID to generation and size of the copies. None at all is an empty answer and no error."""
    code, output, errors = gcloud(stop, "objects", "list", prefix + what + ".zip", "--format=json(name,generation,size)")
    if code:
        raise Unavailable(errors)
    found = {}
    for item in json.loads(output or "[]"):
        run = item["name"].rsplit("/", 1)[-1][:-len(".zip")]
        if RUN.fullmatch(run):
            found[run] = {"generation": str(item["generation"]), "size": int(item["size"])}
    return found


def download(stop, address, target):
    code, _, errors = gcloud(stop, "cp", address, target)
    if code and "matched no objects" in errors:
        raise Problem("The copy in Cloud Storage is gone.")
    if code:
        raise Unavailable(errors)


@contextlib.contextmanager
def opened(path, files):
    """A copy, which has to hold exactly these files. Gives its entries by their path."""
    try:
        with zipfile.ZipFile(path) as archive:
            entries = {entry.filename: entry for entry in archive.infolist()}
            if len(entries) != len(archive.infolist()) or set(entries) != {file["path"] for file in files}:
                raise Problem("The copy in Cloud Storage does not hold the files of this run.")
            yield lambda file: archive.open(entries[file["path"]])
    except (zipfile.BadZipFile, zlib.error, EOFError) as broken:
        raise Problem("The copy in Cloud Storage is damaged.") from broken


# --- To Cloud Storage -----------------------------------------------------------------------------------------------------

def archive(run):
    """Copies the raw files of a run, reads the copy back, and only then writes the note."""
    paths = raw_files(run)
    if not paths:
        return False
    packed, back = os.path.join(private, "up.zip"), os.path.join(private, "back.zip")
    try:
        files = []
        with zipfile.ZipFile(packed, "w", zipfile.ZIP_DEFLATED) as target:
            for path in paths:
                with raw(run, path) as source, target.open(path, "w", force_zip64=True) as entry:
                    files.append(dict(path=path, **stream(source, entry, busy)))
        # Never over another object. One that is there already comes from a start that was interrupted after the upload, or
        # from the time before a snapshot was restored. It counts when it holds the same files.
        _, _, errors = gcloud(busy, "cp", packed, prefix + run + ".zip", "--if-generation-match=0")
        found = listed(busy, run).get(run)
        if not found:
            raise Unavailable(errors or "the copy is not there after the upload")
        download(busy, "%s%s.zip#%s" % (prefix, run, found["generation"]), back)
        with opened(back, files) as entry_of:
            for file in files:
                with entry_of(file) as entry:
                    if not same(stream(entry, None, busy), file):
                        raise Problem("The copy in Cloud Storage differs from the disk.")
    finally:
        for path in (packed, back):
            with contextlib.suppress(FileNotFoundError):
                os.unlink(path)
    if deleted(run):
        return False   # the next start finds the object by its name and deletes it
    write(run, {"generation": found["generation"], "archivedAt": now().strftime(TIME), "files": files,
                "keptUntil": kept(), "problem": None, "problemAt": None})
    return True


def remove(run, note, copies):
    """Takes raw files off the disk: only while their copy is there, and only when they are still the files of the note."""
    if copies.get(run, {}).get("generation") != note["generation"]:
        raise Problem("The copy in Cloud Storage is gone or was replaced. The files stay on the disk.")
    known = {file["path"]: file for file in note["files"]}
    paths = raw_files(run)
    for path in paths:
        with raw(run, path) as source:
            if path not in known or not same(stream(source, None, busy), known[path]):
                raise Problem("The files on the disk are not those of the copy. They stay on the disk.")
    for path in paths:
        if busy():
            raise Interrupted
        if not deleted(run):
            with contextlib.suppress(FileNotFoundError):
                os.unlink(at("runs", run, path))


# --- Back to the disk -----------------------------------------------------------------------------------------------------

def bring_back(run, note, stop):
    """Puts missing raw files back, each in one step and only into a folder that exists, so never into a deleted report. Files
    that are there already stay for another day."""
    wanted = missing(run, note)
    if not wanted:
        if note["keptUntil"] or note["problem"] or mode == "move":
            write(run, dict(note, keptUntil=kept(), problem=None, problemAt=None))
        return
    disk = os.statvfs(data)
    if disk.f_bavail * disk.f_frsize < sum(file["size"] for file in wanted) + SPARE:
        raise Problem("The disk of Kronos is almost full.")
    packed, work = os.path.join(private, "down.zip"), at("evidence", "work")
    shutil.rmtree(work, ignore_errors=True)
    try:
        # The object may have another generation after it was restored in Cloud Storage. Only its content counts.
        download(stop, prefix + run + ".zip", packed)
        os.mkdir(work)
        with opened(packed, note["files"]) as entry_of:
            for number, file in enumerate(wanted):
                with entry_of(file) as entry, open(os.path.join(work, str(number)), "xb") as target:
                    found = stream(entry, target, stop)
                    target.flush()
                    os.fsync(target.fileno())
                if not same(found, file):
                    raise Problem("The copy in Cloud Storage is damaged.")
        # First the note, so that no archive takes the files away again.
        write(run, dict(note, keptUntil=kept(), problem=None, problemAt=None))
        for number, file in enumerate(wanted):
            target = at("runs", run, file["path"])
            if deleted(run) or not is_folder(os.path.dirname(target)):
                return
            with contextlib.suppress(FileNotFoundError, NotADirectoryError):
                os.replace(os.path.join(work, str(number)), target)
                sync(os.path.dirname(target))
    finally:
        shutil.rmtree(work, ignore_errors=True)
        with contextlib.suppress(FileNotFoundError):
            os.unlink(packed)


@contextlib.contextmanager
def turn():
    """Archive and fetch work on one run at a time and never together."""
    with open(os.open(at("evidence", "lock"), os.O_RDWR | os.O_CREAT | os.O_NOFOLLOW, 0o600), "r+b") as file:
        fcntl.flock(file, fcntl.LOCK_EX)
        yield


def requests():
    return [name for name in names("evidence", "requests") if is_file(at("evidence", "requests", name))]


def answer(run):
    """One request of the portal. It goes only after its answer, and stays when a load interrupts it."""
    request = at("evidence", "requests", run)
    with turn():
        if not is_file(request):
            return
        waits = time.time() - os.lstat(request).st_mtime < FORGOTTEN
        note = note_of(run) if RUN.fullmatch(run) else None
        if waits and note and note["generation"] and not deleted(run):
            try:
                if mode == "disk":
                    raise Problem("Kronos is set to use only its own disk.")
                bring_back(run, note, load_runs)
                say("%s: the raw evidence is on the disk" % run)
            except Problem as problem:
                failed(run, note, problem)
            except Unavailable as problem:
                say("Cloud Storage: %s" % problem)
                failed(run, note, "Cloud Storage does not answer.")
        with contextlib.suppress(FileNotFoundError):
            os.unlink(request)


def serve():
    for run in requests():
        if load_runs():
            return
        try:
            answer(run)
        except Interrupted:
            if ending:
                raise
        except (OSError, ValueError, KeyError) as problem:
            say("%s: %s: %s" % (run, type(problem).__name__, problem))


def fetch():
    while requests():
        serve()
        if requests():
            time.sleep(0.5)   # a load is running, or somebody asked just now
    return 0


# --- The archive, run by run ----------------------------------------------------------------------------------------------

def each(runs, work):
    """One run after another while Kronos is idle. Who waits for a download comes in between. Returns the problems."""
    problems = 0
    for run in runs:
        if busy():
            raise Interrupted
        serve()
        try:
            with turn():
                note = note_of(run)
                try:
                    work(run, note)
                except Problem as problem:
                    problems += 1
                    failed(run, note, problem)
        except (OSError, ValueError, KeyError) as problem:
            problems += 1
            say("%s: %s: %s" % (run, type(problem).__name__, problem))
    return problems


def archive_all():
    done = dict.fromkeys(("copied", "removed from the disk", "brought back", "deleted with their report"), 0)

    def forget(run, note):
        if run in copies:
            code, _, errors = gcloud(busy, "rm", "%s%s.zip#%s" % (prefix, run, copies[run]["generation"]))
            if code:
                raise Unavailable(errors)
            done["deleted with their report"] += 1
        if note:
            os.unlink(at("evidence", "archived", run + ".json"))

    def copy(run, note):
        if note and (note["generation"] or now() - moment(note["problemAt"]) < RETRY):
            return
        if finished(run) and not deleted(run):
            done["copied"] += archive(run)

    def settle(run, note):
        """What the mode asks for: with copy everything is on the disk for good, with move for a day."""
        if not note["generation"] or deleted(run) or not is_folder(at("runs", run)):
            return
        if mode == "copy":
            away = bool(missing(run, note))
            if away or note["keptUntil"]:
                bring_back(run, note, busy)
                done["brought back"] += away
        elif not note["keptUntil"]:
            write(run, dict(note, keptUntil=kept()))
        elif moment(note["keptUntil"]) <= now() and raw_files(run):
            remove(run, note, copies)
            done["removed from the disk"] += 1

    problems = 0
    try:
        if busy():
            raise Interrupted
        copies = listed(busy)
        # Also a copy without a note, which a start leaves that was interrupted after the upload.
        problems += each([run for run in sorted(set(copies) | set(noted())) if deleted(run)], forget)
        # The newest first: somebody downloads them next.
        problems += each([run for run in reversed(names("runs")) if RUN.fullmatch(run)], copy)
        if mode == "move":
            copies = listed(busy)
        problems += each(noted(), settle)
        say("raw evidence: " + ", ".join("%d %s" % (number, what) for what, number in done.items()))
    except Interrupted:
        say("raw evidence: a benchmark, a cleanup or a pause comes first. The next start goes on")
    return problems


# --- Counts ---------------------------------------------------------------------------------------------------------------

def counted():
    """What is where, from the disk alone. Reports that are deleted do not count."""
    count = dict.fromkeys(("runs", "copied", "waiting", "away", "leaving", "problems", "disk", "files", "bytes"), 0)
    for run in names("runs"):
        if not RUN.fullmatch(run) or deleted(run):
            continue
        note = note_of(run)
        try:
            paths = raw_files(run)
        except Problem:
            paths = []
        count["disk"] += sum(os.lstat(at("runs", run, path)).st_size for path in paths)
        count["problems"] += bool(note and note["problem"])
        if note and note["generation"]:
            count["copied"] += 1
            count["away"] += bool(missing(run, note))
            count["leaving"] += bool(note["keptUntil"])
            count["files"] += len(note["files"])
            count["bytes"] += sum(file["size"] for file in note["files"])
        elif paths:
            count["waiting"] += finished(run)
        count["runs"] += bool(paths or note and note["files"])
    return count


def megabytes(size):
    return "%.1f MB" % (size / 1e6)


def line(count):
    return "raw evidence (%s): %d run(s), %s on the disk; %d copied to Cloud Storage, %d only there, %d not copied yet, " \
           "%d problem(s)" % (mode, count["runs"], megabytes(count["disk"]), count["copied"], count["away"],
                              count["waiting"], count["problems"])


def is_settled(count):
    return not count["away"] and not count["leaving"]


def state():
    count = counted()
    print(line(count))
    print("everything is on the disk for good, as a version without Cloud Storage needs it: %s"
          % ("yes" if is_settled(count) else "no"))
    if mode == "disk":
        return 0
    notes = {run: note_of(run) for run in noted()}
    copies = listed(lambda: False)
    wrong = [run for run, note in notes.items() if note["generation"] and not deleted(run)
             and copies.get(run, {}).get("generation") != note["generation"]]
    print("copied files: %d, %s before compression" % (count["files"], megabytes(count["bytes"])))
    print("objects in the bucket: %d, %s" % (len(copies), megabytes(sum(item["size"] for item in copies.values()))))
    print("copies that are gone or were replaced: %s" % (", ".join(wrong) or "0"))
    print("objects without a note, for example of runs after a restored snapshot: %d"
          % len([run for run in copies if run not in notes and not deleted(run)]))
    print("copies of deleted reports, which the next archive deletes: %d" % len([run for run in copies if deleted(run)]))
    return len(wrong) + count["problems"]


def end(*_):
    global ending
    ending = True
    raise Interrupted


def main():
    global private
    os.umask(0o077)
    if command == "status-line":
        print(line(counted()))
        return 0
    if command == "settled":
        return not is_settled(counted())
    if command == "archive" and mode == "disk":
        return 0
    signal.signal(signal.SIGTERM, end)
    signal.signal(signal.SIGINT, end)
    private = tempfile.mkdtemp(prefix="kronos-evidence-")
    try:
        return {"archive": archive_all, "fetch": fetch, "state": state}[command]()
    except Interrupted:
        return 0
    except Unavailable as problem:
        say("Cloud Storage: %s" % problem)
        return 1
    finally:
        shutil.rmtree(private, ignore_errors=True)


sys.exit(1 if main() else 0)
