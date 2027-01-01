"""Raw evidence of finished runs in Cloud Storage (decision 120). On the VM only, called by kronosctl, never as root.

Only records.txt and audit.json: nothing changes them after a run, and only the download of the evidence reads them.
    archive      copies them, checks the copy, and with the mode move removes them from the disk a day later
    fetch        brings back what the portal asks for
    state        counts, compared with the bucket
    status-line  the same in one line, from the disk alone
    settled      exit code 0 when every file is on the disk for good
    ready        exit code 0 when copy has proven itself, so that move may begin; otherwise it says what is missing
Modes: disk (no Cloud Storage), copy (everything stays on the disk too), move (the disk keeps the files for a day).
Without the last argument "approved", files only come back: nothing is uploaded and nothing leaves the disk.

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
SILENT = 3                            # runs in a row without an answer of Cloud Storage, after which the rest waits
SETTLING = 3600                       # seconds after its end in which a run may still wait for its first copy
SPARE = 1 << 30                       # bytes that stay free on the disk
TIME = "%Y-%m-%dT%H:%M:%S.%fZ"

command, data, mode, bucket, permission = sys.argv[1:]
approved = permission == "approved"
private = ""                          # a folder that no container sees
ending = False


class Interrupted(Exception):
    """A benchmark needs the machine, or the service ends. Nothing is half done, and the next start goes on."""


class Problem(Exception):
    """One run is not as it has to be, in a sentence that the portal may show. Its files stay where they are. It is looked at
    again after RETRY, or the next time when that costs no transfer or may well succeed (soon)."""

    def __init__(self, text, soon=False):
        super().__init__(text)
        self.soon = soon


class Unavailable(Exception):
    """Cloud Storage does not answer as expected, so nothing new is known. The text is for administrators."""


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


GOOD = {"problem": None, "problemAt": None, "soon": False}


def failed(run, note, problem, soon=False):
    say("%s: %s" % (run, problem))
    write(run, dict(note or {"bucket": bucket, "generation": None, "files": [], "keptUntil": None},
                    problem=str(problem), problemAt=now().strftime(TIME), soon=soon))


def waits(note):
    """Has this run a problem that is not worth another transfer yet?"""
    return bool(note and note["problem"] and not note.get("soon") and now() - moment(note["problemAt"]) < RETRY)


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


def address(run, generation=None, where=None):
    """The copy of a run, in the bucket of the settings or in the one that its note names."""
    return "gs://%s/raw-evidence/%s.zip%s" % (where or bucket, run, "#" + generation if generation else "")


def bucket_of(note):
    return note.get("bucket") or bucket


def listed(stop, what="*"):
    """Run ID to generation and size of the copies. None at all is an empty answer and no error."""
    code, output, errors = gcloud(stop, "objects", "list", address(what), "--format=json(name,generation,size)")
    if code:
        raise Unavailable(errors)
    found = {}
    for item in json.loads(output or "[]"):
        run = item["name"].rsplit("/", 1)[-1][:-len(".zip")]
        if RUN.fullmatch(run):
            found[run] = {"generation": str(item["generation"]), "size": int(item["size"])}
    return found


def download(stop, source, target):
    code, _, errors = gcloud(stop, "cp", source, target)
    if code and "matched no objects" in errors:
        raise Problem("The copy in Cloud Storage is gone.", soon=True)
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

def compare(source, files):
    """Reads a copy back. It has to hold exactly these files, by size and SHA-256."""
    back = os.path.join(private, "back.zip")
    try:
        download(busy, source, back)
        with opened(back, files) as entry_of:
            for file in files:
                with entry_of(file) as entry:
                    if not same(stream(entry, None, busy), file):
                        raise Problem("The copy in Cloud Storage differs from the files of this run.")
    finally:
        with contextlib.suppress(FileNotFoundError):
            os.unlink(back)


def archive(run, note=None):
    """Copies the raw files of a run, reads the copy back, and only then writes the note. When there is a note already, its
    copy is lost or in another bucket. Then it is made again, but only from exactly the files that were copied before."""
    paths = raw_files(run)
    if not paths:
        return False
    packed = os.path.join(private, "up.zip")
    try:
        files = []
        with zipfile.ZipFile(packed, "w", zipfile.ZIP_DEFLATED) as target:
            for path in paths:
                with raw(run, path) as source, target.open(path, "w", force_zip64=True) as entry:
                    files.append(dict(path=path, **stream(source, entry, busy)))
        known = {file["path"]: file for file in note["files"]} if note else {}
        if note and (set(known) != set(paths) or not all(same(file, known[file["path"]]) for file in files)):
            raise Problem("The copy in Cloud Storage is gone, and the files on the disk are not those that were copied.")
        # Never over another object. One that is there already comes from a start that was interrupted after the upload, or
        # from the time before a snapshot was restored. It counts when it holds the same files.
        _, _, errors = gcloud(busy, "cp", packed, address(run), "--if-generation-match=0")
        found = listed(busy, run).get(run)
        if not found:
            raise Unavailable(errors or "the copy is not there after the upload")
        compare(address(run, found["generation"]), files)
    finally:
        with contextlib.suppress(FileNotFoundError):
            os.unlink(packed)
    if deleted(run):
        return False   # the next start finds the object by its name and deletes it
    write(run, dict(GOOD, bucket=bucket, generation=found["generation"], archivedAt=now().strftime(TIME), files=files,
                    keptUntil=kept()))
    return True


def confirm(run, note, generation):
    """Takes a copy with another generation, which somebody has restored, or one after a problem. Only its content decides,
    and until then nothing relies on it: remove() asks for the generation of the note."""
    compare(address(run, generation), note["files"])
    if not deleted(run):
        write(run, {**note, **GOOD, "bucket": bucket, "generation": generation})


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
            write(run, {**note, **GOOD, "keptUntil": kept()})
        return
    disk = os.statvfs(data)
    if disk.f_bavail * disk.f_frsize < sum(file["size"] for file in wanted) + SPARE:
        raise Problem("The disk of Kronos is almost full.", soon=True)
    packed, work = os.path.join(private, "down.zip"), at("evidence", "work")
    shutil.rmtree(work, ignore_errors=True)
    try:
        # The object may have another generation after it was restored in Cloud Storage. Only its content counts.
        download(stop, address(run, where=bucket_of(note)), packed)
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
        write(run, {**note, **GOOD, "keptUntil": kept(), "restoredAt": now().strftime(TIME)})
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
                failed(run, note, problem, problem.soon)
            except Unavailable as problem:
                say("Cloud Storage: %s" % problem)
                failed(run, note, "Cloud Storage does not answer.", soon=True)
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
        except Exception as problem:
            say("%s: %s: %s" % (run, type(problem).__name__, problem))
            # Whoever still waits asks again. A request that stayed would keep this service busy for ever.
            with contextlib.suppress(OSError):
                os.unlink(at("evidence", "requests", run))


def fetch():
    # As long as anything is there, also what is no request: systemd would start this again at once, and again.
    while names("evidence", "requests"):
        serve()
        if names("evidence", "requests"):
            time.sleep(0.5)   # a load is running, or somebody asked just now
    return 0


# --- The archive, run by run ----------------------------------------------------------------------------------------------

def each(runs, work):
    """One run after another while Kronos is idle. Who waits for a download comes in between. What is wrong with one run
    never holds up the others; only after several without an answer of Cloud Storage the rest waits. Returns the problems."""
    problems = silent = 0
    for run in runs:
        if busy():
            raise Interrupted
        serve()
        try:
            with turn():
                note = note_of(run)
                try:
                    work(run, note)
                    silent = 0
                except Problem as problem:
                    problems += 1
                    silent = 0
                    failed(run, note, problem, problem.soon)
        except Interrupted:
            raise
        except Unavailable as problem:
            problems += 1
            silent += 1
            say("%s: Cloud Storage: %s" % (run, problem))
            if silent == SILENT:
                say("Cloud Storage does not answer. The next start goes on")
                break
        except Exception as problem:
            problems += 1
            say("%s: %s: %s" % (run, type(problem).__name__, problem))
    return problems


def archive_all():
    done = dict.fromkeys(("copied", "copied again", "confirmed", "removed from the disk", "brought back",
                          "deleted with their report"), 0)

    def forget(run, note):
        """Also a copy without a note, which a start leaves that was interrupted after the upload."""
        if not deleted(run):
            return
        if run in copies:
            code, _, errors = gcloud(busy, "rm", address(run, copies[run]["generation"]))
            if code and "matched no objects" not in errors:
                raise Unavailable(errors)
            done["deleted with their report"] += 1
        if note:
            if note["generation"] and bucket_of(note) != bucket:
                say("%s: the report is deleted. Delete its copy in gs://%s by hand" % (run, bucket_of(note)))
            os.unlink(at("evidence", "archived", run + ".json"))

    def copy(run, note):
        """Every finished run has a copy in the bucket of the settings, and the note says which."""
        if waits(note) or deleted(run) or not finished(run):
            return
        if not note or not note["generation"]:
            done["copied"] += approved and archive(run)
            return
        found, elsewhere = copies.get(run, {}).get("generation"), bucket_of(note) != bucket
        if found and (found != note["generation"] or elsewhere or note["problem"]):
            confirm(run, note, found)
            done["confirmed"] += 1
        elif not found and not missing(run, note):
            done["copied again"] += approved and archive(run, note)
        elif not found and not elsewhere:
            raise Problem("The copy in Cloud Storage is gone, and the files are not on the disk.", soon=True)

    def settle(run, note):
        """What the mode asks for: with copy everything is on the disk for good, with move for a day."""
        if not note["generation"] or waits(note) or deleted(run) or not is_folder(at("runs", run)):
            return
        if mode == "copy":
            away = bool(missing(run, note))
            if away or note["keptUntil"]:
                bring_back(run, note, busy)
                done["brought back"] += away
        elif not approved:
            return
        elif not note["keptUntil"]:
            write(run, dict(note, keptUntil=kept()))
        elif moment(note["keptUntil"]) <= now() and raw_files(run):
            remove(run, note, copies)
            done["removed from the disk"] += 1

    problems = 0
    try:
        if busy():
            raise Interrupted
        if not approved:
            say("raw evidence: %s. Files only come back" % PAUSED)
        copies = listed(busy)
        problems += each(sorted(set(copies) | set(noted())), forget)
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

PAUSED = "this setting is not approved on this VM, so nothing is uploaded and nothing leaves the disk. Run deploy.sh up"


def noted_reports():
    """Run ID to note, without the deleted reports. What cannot be read is left out: counted() counts it."""
    found = {}
    for run in noted():
        with contextlib.suppress(OSError, ValueError, AttributeError):
            if not deleted(run):
                found[run] = note_of(run)
    return found


def surely_deleted(run):
    with contextlib.suppress(OSError, ValueError, AttributeError):
        return deleted(run)
    return False


def astray(copies):
    """Runs whose copy is gone, was replaced or is in another bucket."""
    return [run for run, note in noted_reports().items() if note["generation"] and (
        bucket_of(note) != bucket or copies.get(run, {}).get("generation") != note["generation"])]


def counted():
    """What is where, from the disk alone. Reports that are deleted do not count."""
    count = dict.fromkeys(("runs", "copied", "waiting", "late", "away", "leaving", "problems", "unread", "disk", "files",
                           "bytes"), 0)
    for run in names("runs"):
        if not RUN.fullmatch(run):
            continue
        try:
            if deleted(run):
                continue
            note = note_of(run)
            ended = finished(run)
        except (OSError, ValueError, AttributeError) as problem:
            print("kronosctl: %s: %s: %s" % (run, type(problem).__name__, problem), file=sys.stderr)
            count["problems"] += 1
            count["unread"] += 1
            continue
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
        elif paths and ended:
            count["waiting"] += 1
            count["late"] += time.time() - os.stat(at("runs", run, "status.json")).st_mtime > SETTLING
        count["runs"] += bool(paths or note and note["files"])
    return count


def megabytes(size):
    return "%.1f MB" % (size / 1e6)


def line(count):
    return "raw evidence (%s): %d run(s), %s on the disk; %d copied to Cloud Storage, %d only there, %d not copied yet, " \
           "%d problem(s)%s" % (mode, count["runs"], megabytes(count["disk"]), count["copied"], count["away"],
                                count["waiting"], count["problems"], "" if approved or mode == "disk" else "; " + PAUSED)


def is_settled(count):
    return not count["away"] and not count["leaving"] and not count["unread"]


def ready():
    """Whether copy has proven itself: every run has its copy, and files have really come back from this bucket."""
    if mode != "copy" or not approved:
        print("kronosctl: move needs KRONOS_EVIDENCE=copy first, approved and running on this VM")
        return 1
    count, wrong = counted(), astray(listed(lambda: False))
    missing_yet = [text for text, is_missing in (
        ("%d problem(s), see evidence-state" % count["problems"], count["problems"]),
        ("%d run(s) of more than an hour ago are not copied" % count["late"], count["late"]),
        ("%d run(s) are not on the disk for good" % (count["away"] + count["leaving"]), not is_settled(count)),
        ("copies that are gone or were replaced: %s" % ", ".join(wrong), wrong),
        ("nothing has been copied yet", not count["copied"]),
        ("no raw files have come back from this bucket yet: put those of one run aside and download its evidence",
         not any(note.get("restoredAt") and bucket_of(note) == bucket for note in noted_reports().values())),
    ) if is_missing]
    for text in missing_yet:
        print("kronosctl: not ready for move: " + text)
    return len(missing_yet)


def state():
    count = counted()
    print(line(count))
    print("everything is on the disk for good, as a version without Cloud Storage needs it: %s"
          % ("yes" if is_settled(count) else "no"))
    if mode == "disk":
        return 0
    copies = listed(lambda: False)
    wrong = astray(copies)
    gone = [run for run in copies if surely_deleted(run)]
    print("copied files: %d, %s before compression" % (count["files"], megabytes(count["bytes"])))
    print("objects in the bucket: %d, %s" % (len(copies), megabytes(sum(item["size"] for item in copies.values()))))
    print("copies that are gone or were replaced: %s" % (", ".join(wrong) or "0"))
    print("objects without a note, for example of runs after a restored snapshot: %d"
          % len(set(copies) - set(noted()) - set(gone)))
    print("copies of deleted reports, which the next archive deletes: %d" % len(gone))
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
        return {"archive": archive_all, "fetch": fetch, "state": state, "ready": ready}[command]()
    except Interrupted:
        return 0
    except Unavailable as problem:
        say("Cloud Storage: %s" % problem)
        return 1
    finally:
        shutil.rmtree(private, ignore_errors=True)


sys.exit(1 if main() else 0)
