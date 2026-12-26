#!/usr/bin/env python3
"""
Uses a build of Cuttle Apps on an Android emulator the way a person would: opens each screen,
updates an older CuttleNotes with it, then installs CuttleNotes from nothing. Any crash fails it.

apks/CuttleApps.apk is what's tried. If older/CuttleApps.apk is there, that's installed first and
then updated. If apks/debug-tests.apk is there, the instrumented tests run as well.

With a word after it, only a part is tried, for other Android versions: "downloads" leaves and cancels a
download, "waits" updates an app that's in use, and "old" opens every screen and installs an app.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = "io.github.shoalapps.shoal"
NOTES = "io.github.shoalapps.squill"
TUBE = "io.github.shoalapps.swordfish"
SHOTS = Path("shots")
SHOTS.mkdir(exist_ok=True)
log = (SHOTS / "log.txt").open("w")
taken = 0


def adb(*args, timeout=120):
    try:
        done = subprocess.run(["adb", *args], capture_output=True, text=True, errors="replace", timeout=timeout)
        return done.stdout + done.stderr
    except subprocess.TimeoutExpired:
        return "TIMEOUT"


def shell(command, timeout=120):
    return adb("shell", command, timeout=timeout)


def note(message):
    print(message, flush=True)
    print(message, file=log, flush=True)


def fail(message):
    shot("failed")
    note(f"FAILED: {message}")
    note(shell("logcat -d -s CuttleApps WM-WorkerWrapper WM-SystemJobScheduler WM-GreedyScheduler"))
    # Why Android hasn't started the hourly check, if it hasn't.
    note("\n".join(shell(f"dumpsys jobscheduler {PKG}").splitlines()[:80]))
    note(shell("logcat -d -t 400"))
    sys.exit(1)


def shot(name):
    global taken
    taken += 1
    with (SHOTS / f"{taken:02d}_{name}.png").open("wb") as out:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=out, timeout=60)


def nodes():
    """(text, x, y, top, bottom) of everything on screen with words, buttons described by an icon included."""
    for _ in range(4):
        if "dumped" in shell("uiautomator dump /sdcard/ui.xml", timeout=40):
            break
        time.sleep(1)
    else:
        return []
    found = []
    try:
        root = ET.fromstring(shell("cat /sdcard/ui.xml").strip())
    except ET.ParseError:
        return []
    for node in root.iter("node"):
        words = node.get("text") or node.get("content-desc")
        edges = [int(n) for n in re.findall(r"\d+", node.get("bounds", ""))]
        if words and len(edges) == 4:
            found.append((words, (edges[0] + edges[2]) // 2, (edges[1] + edges[3]) // 2, edges[1], edges[3]))
    # A slow emulator's own apps can stop answering, which covers the screen. Cuttle Apps doing so still fails the run.
    stuck = next((n for n in found if n[0].endswith("isn't responding")), None)
    if stuck and not stuck[0].startswith("Cuttle Apps"):
        note(f"{stuck[0]}; closing it")
        # Waiting only brings the message back, so it's closed; the launcher starts again by itself.
        if button := next((n for n in found if n[0] == "Close app"), None):
            shell(f"input tap {button[1]} {button[2]}")
        return []
    return found


def find(text, near=None, seen=None):
    """The thing saying exactly this; with [near], the one in the row starting with that text."""
    seen = nodes() if seen is None else seen
    matches = [n for n in seen if n[0] == text]
    if near is not None:
        rows = [n for n in seen if n[0].startswith(near)]
        if not rows:
            return None
        # A card's button sits at its middle, which is well below its title when its words take several lines.
        matches = [n for n in matches if rows[0][3] - 60 <= n[2] <= rows[0][4] + 150]
        matches.sort(key=lambda n: abs(n[2] - rows[0][2]))
    return matches[0] if matches else None


def tap(node):
    shell(f"input tap {node[1]} {node[2]}")
    time.sleep(1.5)


def wait(what, check, seconds=60):
    end = time.time() + seconds
    while time.time() < end:
        result = check()
        if result:
            return result
        time.sleep(1.5)
    note("On screen: " + " | ".join(n[0] for n in nodes()))
    fail(f"timed out waiting for {what}")


def build_of(pkg):
    match = re.search(r"versionCode=(\d+)", shell(f"dumpsys package {pkg}"))
    return int(match.group(1)) if match else None


def install(path, *options):
    said = adb("install", *options, str(path), timeout=300)
    if "Success" not in said:
        fail(f"couldn't install {path}: {said}")


def crashes():
    lines = shell("logcat -d -b crash,main AndroidRuntime:E '*:S'")
    if PKG in lines:
        note(lines)
        fail("Cuttle Apps crashed")
    # Android's own message about this is turned off in main().
    if f"ANR in {PKG}" in shell("logcat -d ActivityManager:E '*:S'"):
        fail("Cuttle Apps stopped responding")


def open_app(*extra):
    shell(" ".join(["am start -W -n", f"{PKG}/.MainActivity", *extra]))
    time.sleep(3)
    crashes()


def get_home():
    """Past first-run setup and the question about error reports, to the list of apps."""
    def arrived():
        seen = nodes()
        for answer in ("No thanks", "Don't allow", "Don’t allow"):
            if button := find(answer, seen=seen):
                tap(button)
                return None
        if any(n[0] == "Set up Cuttle Apps" for n in seen):
            shell("input keyevent BACK")
            time.sleep(1.5)
            return None
        return any(n[0].startswith("CuttleNotes") for n in seen)
    wait("the home screen", arrived)


def finish_install(label, before):
    """Waits for CuttleNotes to change, answering Android's own question if it asks one."""
    asked = swum = False

    def done():
        nonlocal asked, swum
        build = build_of(NOTES)
        if build is not None and build != before:
            return build
        seen = nodes()
        if not swum and any(n[0].startswith(("Downloading", "Installing")) for n in seen):
            shot("loading")
            swum = True
        if button := find("Download", seen=seen):
            tap(button)
        elif any(word in n[0] for n in seen for word in ("Do you want to", "Update this app")):
            if button := find(label, seen=seen) or find("Update anyway", seen=seen):
                if not asked:
                    shot("android_asks")
                asked = True
                tap(button)
        return None
    build = wait(f"CuttleNotes to {label.lower()}", done, 240)
    note(f"CuttleNotes: {before} -> {build}, " + ("after Android asked" if asked else "without Android asking"))
    crashes()


def keep_cuttle_apps():
    """Keeps Cuttle Apps on the build being tried, or updating everything would replace it with the last release."""
    if find("Keeping this version"):
        return

    def opened():
        seen = nodes()
        if find("Version", seen=seen):
            return True
        # The rows move as each app's changes load, so a tap can miss.
        rows = [n for n in seen if n[0] == "Cuttle Apps"]
        if len(rows) > 1:
            tap(max(rows, key=lambda n: n[2]))
        return None
    wait("Cuttle Apps' page", opened)
    tap(scroll_to("Keep this version"))
    shell("input keyevent BACK")
    wait("Cuttle Apps to be kept", lambda: find("Keeping this version"))


def scroll_to(text):
    for _ in range(12):
        if found := next((n for n in nodes() if n[0].startswith(text)), None):
            return found
        shell("input swipe 540 1700 540 900 400")
        time.sleep(1)
    fail(f"couldn't find {text}")


def on_widget(text):
    """Something on the widget. The launcher puts it on whichever page has room, so the next one is tried too."""
    if found := find(text):
        return found
    shell("input swipe 950 1300 130 1300 250")
    time.sleep(1.5)
    if found := find(text):
        return found
    shell("input keyevent HOME")
    return None


def run_jobs():
    """Starts Cuttle Apps' background jobs now, and returns them."""
    listed = shell(f"dumpsys jobscheduler {PKG}")
    # WorkManager's jobs are in a namespace of their own on newer Android: "JOB androidx.work.systemjobscheduler:u0a213/3: …".
    jobs = {(space or "", job) for space, job in re.findall(rf"JOB (?:([\w.]+):)?#?u0a\d+/(\d+):[^\n]*{re.escape(PKG)}", listed)}
    note(f"Scheduled jobs: {jobs}")
    if not jobs:
        note("\n".join(line for line in listed.splitlines() if "JOB" in line))
        fail("the hourly check isn't scheduled")
    for space, job in jobs:
        note(shell(" ".join(["cmd jobscheduler run -f", f"-n {space}" if space else "", PKG, job])))
    return jobs


def waits(screen_off=False):
    """
    An update that arrives while CuttleNotes is being used waits, as it would close it. WorkManager only runs
    the hourly check early the first time, so this starts afresh, and it can't begin until there's a connection.
    Before Android 14, only [screen_off] shows that nothing is in use.
    """
    adb("uninstall", NOTES)
    shell(f"pm clear {PKG}")
    shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    shell(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow")
    install("older/Squill.apk", "-i", PKG)
    shell(f"pm grant {NOTES} android.permission.POST_NOTIFICATIONS")
    before = build_of(NOTES)
    # Everything else has a lot to say about a lost connection, which pushes out what matters.
    shell("logcat -G 8M; logcat -c")
    shell("svc wifi disable; svc data disable")
    time.sleep(5)
    open_app()
    shell(f"monkey -p {NOTES} -c android.intent.category.LAUNCHER 1")
    time.sleep(5)
    process = shell(f"pidof {NOTES}").strip()
    # Mobile data only comes back afterwards, or the check could run on that and leave the download for Wi-Fi.
    shell("svc wifi enable")
    wait("a connection", lambda: re.search(r"Active default network: \d+", shell("dumpsys connectivity | grep 'Active default network'")))
    # Android may hold back an app that isn't on screen, and then its first check is started here. Not otherwise:
    # that would use up the second try, which can be started early only once.
    time.sleep(20)
    if "Hourly check" not in shell("logcat -d -s CuttleApps"):
        run_jobs()
    wait("the update to wait", lambda: "CuttleNotes is in use" in shell("logcat -d -s CuttleApps"), 180)
    if build_of(NOTES) != before or not process or shell(f"pidof {NOTES}").strip() != process:
        fail("CuttleNotes was closed while in use")
    shell("input keyevent HOME")
    open_app()
    get_home()
    wait("the list to say it waits", lambda: find("Updates by itself once you're not using it"))
    shot("update_waits")
    shell("input keyevent HOME")
    if screen_off:
        shell("input keyevent SLEEP")
    time.sleep(3)
    run_jobs()
    after = wait("the update once it's not in use", lambda: (lambda build: build != before and build)(build_of(NOTES)), 150)
    note(f"CuttleNotes: {before} -> {after}, by itself after waiting")
    shell("svc data enable")
    crashes()


def main():
    if Path("apks/debug-tests.apk").exists():
        install("apks/debug.apk")
        install("apks/debug-tests.apk", "-t")
        said = shell(f"am instrument -w {PKG}.debug.test/androidx.test.runner.AndroidJUnitRunner", timeout=400)
        note(said)
        if not re.search(r"^OK \(", said, re.M):
            fail("instrumented tests")
        adb("uninstall", f"{PKG}.debug")

    older = Path("older/CuttleApps.apk")
    if older.exists():
        install(older)
        shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
        open_app()
        get_home()
        shot("last_release")
        before = build_of(PKG)
        install("apks/CuttleApps.apk", "-r")
        note(f"Cuttle Apps: {before} -> {build_of(PKG)}")
        open_app()
        if any(n[0] == "Set up Cuttle Apps" for n in nodes()):
            fail("the update forgot that setup was done")
    else:
        # An older CuttleNotes that Android would ask about, for the first background check to find.
        install("older/Squill.apk")
        install("apks/CuttleApps.apk")
        shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
        open_app()
        shot("setup")
        wait("a notification about the update", lambda: re.search(r"has an update|app updates", shell("dumpsys notification --noredact")), 120)
        shell("cmd statusbar expand-notifications")
        time.sleep(3)
        shot("notification")
        shell("cmd statusbar collapse")
        time.sleep(1)
        # Its button starts the update.
        shell(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow")
        get_home()
        keep_cuttle_apps()
        before = build_of(NOTES)
        shell("input keyevent HOME")
        shell("cmd statusbar expand-notifications")
        tap(wait("the notification's button", lambda: find("Update all") or find("Update")))
        finish_install("Update", before)
        shot("updated_from_notification")
        adb("uninstall", NOTES)
        shell(f"am force-stop {PKG}")
        open_app()
    shell(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow")
    get_home()
    # The hourly check runs for the first time about now; with nothing older installed it has nothing to do.
    time.sleep(15)
    wait("GitHub's answer", lambda: find("Install", near="CuttleNotes"))
    shot("home")

    install("older/Squill.apk", "-i", PKG)
    before = build_of(NOTES)
    shell(f"am force-stop {PKG}")
    open_app()
    button = wait("an update to CuttleNotes", lambda: find("Update", near="CuttleNotes"))
    time.sleep(4)
    shot("update_ready")
    tap(button)
    finish_install("Update", before)
    wait("CuttleNotes to be up to date", lambda: find("Open", near="CuttleNotes"))
    shot("updated")

    tap(next(n for n in nodes() if n[0].startswith("CuttleNotes")))
    wait("CuttleNotes' page", lambda: find("Version"))
    time.sleep(2)
    shot("app_page")
    tap(wait("the button to share it", lambda: find("Share")))
    wait("its code", lambda: find("Send the link"))
    time.sleep(1)
    shot("share")
    shell("input keyevent BACK")
    time.sleep(1.5)
    # Two quick taps make a picture larger and one closes it. The emulator can be too slow to tap twice in
    # a third of a second, which closes it too, so this gets a few tries.
    for attempt in range(4):
        tap(wait("its pictures", lambda: next((n for n in nodes() if n[0].startswith("Picture 1 of")), None)))
        time.sleep(1)
        if attempt == 0:
            shot("picture")
        shell("input tap 540 1200 & sleep 0.12; input tap 540 1200; wait")
        time.sleep(1.5)
        if any(n[0] == "Picture 1 of CuttleNotes" for n in nodes()):
            break
    else:
        fail("tapping a picture twice closed it")
    shot("picture_larger")
    shell("input keyevent BACK")
    time.sleep(1)
    scroll_to("Uninstall")
    shot("app_page_end")
    # A problem goes to GitHub's form, in the browser.
    tap(wait("a way to report a problem", lambda: find("Report a problem")))
    wait("the browser with GitHub", lambda: "dat=https://github.com" in shell("logcat -d -s ActivityTaskManager")
         and "com.android.chrome" in shell("dumpsys activity activities | grep -m1 topResumedActivity"))
    shell("am force-stop com.android.chrome")
    shell(f"am force-stop {PKG}")
    open_app()
    wait("the list of apps again", lambda: find("Settings"))

    adb("uninstall", NOTES)
    shell(f"am force-stop {PKG}")
    open_app()
    tap(wait("CuttleNotes to be offered", lambda: find("Install", near="CuttleNotes")))
    finish_install("Install", None)
    wait("CuttleNotes to be installed", lambda: find("Open", near="CuttleNotes"))
    shot("installed")

    tap(wait("the settings button", lambda: find("Settings")))
    wait("Settings", lambda: any(n[0] == "Install with" or n[0].startswith("Install with") for n in nodes()))
    shot("settings")
    for host, words in (("history", "CuttleNotes"), ("accounts", "YouTube"), ("changes", "CuttleTube")):
        shell("input keyevent BACK")
        shell(f"am force-stop {PKG}")
        open_app("-a android.intent.action.VIEW", f"-d shoal://{host}")
        wait(host, lambda: any(words in n[0] for n in nodes()))
        shot(host)

    # Searches for a word that's on the screen, then for one that no notes have.
    seen = [n[0] for n in nodes()]
    first = next(i for i, text in enumerate(seen) if text.startswith("Build "))
    # Longest first, and only from a change, which is the first thing of several words after a build.
    change = next(text for text in seen[first + 1:] if len(text.split()) > 2 and not text.startswith("Build "))
    word = max(re.findall("[A-Za-z]+", change), key=len)
    note(f"Searching What's new for {word}")
    tap(wait("the search", lambda: find("Search every change")))
    shell(f"input text {word}")
    wait("the change with the word", lambda: any(word in text and len(text.split()) > 2 for text in [n[0] for n in nodes()]) and find("Clear"))
    shot("changes_search")
    tap(find("Clear"))
    wait("an empty search", lambda: find("Search every change"))
    shell("input text qqzzqq")
    wait("nothing to be found", lambda: find("No change mentions that"))
    shot("changes_nothing")
    tap(find("Clear"))
    wait("every change again", lambda: any(n[0].startswith("Build ") for n in nodes()))
    shell(f"am force-stop {PKG}")
    open_app("-a android.intent.action.VIEW", "-d shoal://changes")
    wait("What's new without a keyboard", lambda: any(n[0].startswith("Build ") for n in nodes()))

    # From a change to that app's page, and back by swiping. Slowed down to see it move.
    tap(wait("a build in What's new", lambda: next((n for n in nodes() if n[0].startswith("Build ")), None)))
    button = scroll_to("See this app")
    shell("settings put global animator_duration_scale 10")
    shell(f"input tap {button[1]} {button[2]}")
    time.sleep(1)
    shot("page_opening")
    shell("settings put global animator_duration_scale 0")
    wait("the app's page", lambda: find("Version"))
    shell("input motionevent DOWN 2 1200; input motionevent MOVE 120 1200; input motionevent MOVE 300 1200")
    time.sleep(1)
    shot("swiping_back")
    shell("input motionevent UP 300 1200")
    wait("What's new again", lambda: find("See this app"))
    shell("input keyevent BACK")
    row = wait("the list of apps", lambda: next((n for n in nodes() if n[0].startswith("CuttleTube")), None))
    shell("settings put global animator_duration_scale 10")
    shell(f"input tap {row[1]} {row[2]}")
    time.sleep(1)
    shot("icon_gliding")
    shell("settings put global animator_duration_scale 0")
    wait("CuttleTube's page", lambda: find("Version"))
    shot("cuttletube_page")
    shell("input keyevent BACK")
    wait("the list of apps again", lambda: find("Settings"))

    # A big download, with animations on to see the loading bar move. Stopping the app ends it.
    # Nothing can be read while the sea moves, so the button is found first.
    shell(f"am force-stop {PKG}")
    open_app()
    button = wait("CuttleTube to be offered", lambda: find("Install", near="CuttleTube"))
    time.sleep(3)
    button = find("Install", near="CuttleTube") or button
    shell("settings put global animator_duration_scale 1")
    shell(f"am force-stop {PKG}")
    open_app()
    shot("sea")
    shell("input tap 540 650")
    time.sleep(.5)
    shot("lap")
    shell(f"input tap {button[1]} {button[2]}")
    for _ in range(4):
        shot("downloading")
    crashes()

    # Stopped part-way and opened again, it carries on from there. (Nothing can be read while the bar moves.)
    def percent():
        seen = nodes()
        for n in seen:
            if match := re.match(r"Downloading (\d+)%", n[0]):
                return int(match.group(1))
        # The emulator is sometimes on its mobile connection, which Cuttle Apps asks about first.
        if button := find("Download", seen=seen):
            tap(button)
        return None

    def far_enough():
        now = percent()
        return now if now is not None and now >= 40 else None

    shell("settings put global animator_duration_scale 0")
    shell(f"am force-stop {PKG}")
    open_app()
    # On a fast connection it could all arrive between two looks at the screen. This is about 2 MB a second.
    adb("emu", "network", "speed", "15000")
    tap(wait("CuttleTube to be offered again", lambda: find("Install", near="CuttleTube")))
    reached = wait("part of CuttleTube", far_enough, 240)
    shell(f"am force-stop {PKG}")
    open_app()
    button = wait("CuttleTube to be offered once more", lambda: find("Install", near="CuttleTube"))
    shell(f"input tap {button[1]} {button[2]}")
    carried_on = wait("the download to carry on", percent)
    note(f"CuttleTube's download: stopped at {reached}%, carried on at {carried_on}%")
    shot("carried_on")
    if carried_on < reached:
        fail("the download started again from nothing")

    # Left on its own, it carries on, then a notification leads back to Android's question.
    shell("input keyevent HOME")
    shell("cmd statusbar expand-notifications")
    for _ in range(2):
        time.sleep(3)
        shot("downloading_away")
    shell("cmd statusbar collapse")
    if "DownloadService" not in shell(f"dumpsys activity services {PKG}"):
        note("The download was already over")
    adb("emu", "network", "speed", "full")
    wait("CuttleTube to be ready to install", lambda: "Ready to install: CuttleTube" in shell("dumpsys notification --noredact"), 240)
    if PKG in shell("dumpsys activity activities | grep -m1 topResumedActivity"):
        fail("Cuttle Apps came to the front by itself")
    shell("cmd statusbar expand-notifications")
    time.sleep(3)
    shot("ready_to_install")
    tap(wait("that notification", lambda: find("Ready to install: CuttleTube")))
    tap(wait("Android's question", lambda: find("Install") if any("Do you want to" in n[0] for n in nodes()) else None))
    if older.exists():
        wait("CuttleTube to be installed", lambda: build_of(TUBE), 120)
        wait("the list to show it", lambda: find("Open", near="CuttleTube"))
    else:
        # A pull request's build isn't signed with the release key, so Android refuses to have both: they share a permission.
        wait("Android's answer about CuttleTube", lambda: any("DUPLICATE_PERMISSION" in n[0] for n in nodes()), 120)
    crashes()
    if "DownloadService" in shell(f"dumpsys activity services {PKG}"):
        fail("the download's service is still running")
    adb("uninstall", TUBE)
    shell(f"am force-stop {PKG}")

    # The widget: added from Settings, then its button starts the update.
    open_app()
    get_home()
    keep_cuttle_apps()
    tap(find("Settings"))
    tap(scroll_to("Add the widget"))
    shot("adding_widget")
    tap(wait("the launcher's question", lambda: find("Add to home screen") or find("Add to Home screen") or find("Add automatically")))
    adb("uninstall", NOTES)
    install("older/Squill.apk", "-i", PKG)
    before = build_of(NOTES)
    shell(f"am force-stop {PKG}")
    open_app()
    shell("input keyevent HOME")
    wait("the widget to show the update", lambda: on_widget("1 update ready"))
    shot("widget")
    tap(find("Update all"))
    finish_install("Update", before)
    shell("input keyevent HOME")
    wait("the widget to see it's done", lambda: on_widget("All your apps are up to date"))
    shot("widget_done")
    # The launcher may suggest the app too, further down.
    tap(min((n for n in nodes() if n[0] == "CuttleNotes"), key=lambda n: n[2]))
    wait("the widget to open CuttleNotes", lambda: any(n[0].startswith("Allow CuttleNotes") for n in nodes())
         or NOTES in shell("dumpsys activity activities | grep -m1 topResumedActivity"))
    shell("input keyevent HOME")
    tap(min((n for n in nodes() if n[0] == "CuttleFeed"), key=lambda n: n[2]))
    wait("CuttleFeed's page", lambda: find("Source code") or find("Share"))
    shell("input keyevent HOME")

    # The Quick Settings tile, which starts the update.
    tile = f"{PKG}/.widget.UpdateTile"
    adb("uninstall", NOTES)
    install("older/Squill.apk", "-i", PKG)
    before = build_of(NOTES)
    shell(f"cmd statusbar add-tile {tile}")
    shell(f"am force-stop {PKG}")
    open_app()
    wait("an update for the tile", lambda: find("Update", near="CuttleNotes"))
    shell("input keyevent HOME")
    shell("cmd statusbar expand-settings")
    time.sleep(4)
    shot("tile")
    wait("the tile to show the update", lambda: any("1 update ready" in n[0] for n in nodes()), 30)
    shell(f"cmd statusbar click-tile {tile}")
    finish_install("Update", before)

    # Cuttle Apps replacing itself, which closes it. The same build does here.
    shell("cmd notification cancel_all")
    install("apks/CuttleApps.apk", "-r")
    wait("Cuttle Apps to say it was updated", lambda: "Updated Cuttle Apps" in shell("dumpsys notification --noredact"), 40)
    shell("cmd statusbar expand-notifications")
    time.sleep(3)
    shot("updated_itself")
    tap(wait("that notification", lambda: find("Updated Cuttle Apps")))
    wait("Cuttle Apps to open from it", lambda: PKG in shell("dumpsys activity activities | grep -m1 topResumedActivity"), 30)

    # As wide as a tablet, there's room for two panes.
    shell("wm size 2560x1600")
    shell("wm density 320")
    shell(f"am force-stop {PKG}")
    open_app()
    get_home()
    wait("what's new beside the list", lambda: find("All") and find("Settings"))
    time.sleep(2)
    shot("wide")
    tap(min((n for n in nodes() if n[0].startswith("CuttleNotes")), key=lambda n: n[1]))
    wait("CuttleNotes' page beside the list", lambda: find("Version") and find("Settings"))
    time.sleep(2)
    shot("wide_app")
    shell("input keyevent BACK")
    wait("what's new again", lambda: find("All") and not find("Version"))
    shell("wm size reset")
    shell("wm density reset")

    # In German, the main screens shouldn't fall back to English.
    shell(f"cmd locale set-app-locales {PKG} --user 0 --locales de")
    shell(f"am force-stop {PKG}")
    open_app()
    wait("the list in German", lambda: find("Einstellungen") and (find("Installiert") or find("Aktuell")))
    time.sleep(2)
    shot("german")
    tap(find("Einstellungen"))
    time.sleep(2)
    shot("german_settings")
    shell(f"cmd locale set-app-locales {PKG} --user 0 --locales ja")
    shell(f"am force-stop {PKG}")
    open_app()
    wait("the list in Japanese", lambda: find("設定"))
    time.sleep(2)
    shot("japanese")
    tap(find("設定"))
    time.sleep(2)
    shot("japanese_settings")
    shell(f"am force-stop {PKG}")
    open_app("-a android.intent.action.VIEW", "-d shoal://checkup")
    wait("the check-up in Japanese", lambda: find("GitHub は応答しています"))
    time.sleep(2)
    shot("japanese_checkup")
    shell(f"cmd locale set-app-locales {PKG} --user 0 --locales ''")

    # What keeps updates away is said on the home screen, until it's put aside.
    shell(f"cmd appops set {PKG} RUN_ANY_IN_BACKGROUND ignore")
    shell(f"am force-stop {PKG}")
    open_app()
    wait("the home screen to say what's wrong", lambda: find("Android blocks Cuttle Apps in the background"))
    shot("home_notice")
    tap(find("See what to do"))
    wait("the check-up", lambda: find("Check-up") and find("Android blocks Cuttle Apps in the background"))
    shell("input keyevent BACK")
    tap(wait("the card again", lambda: find("Not now")))
    wait("the card to go", lambda: (lambda seen: find("Settings", seen=seen) and not find("Not now", seen=seen))(nodes()))
    shell(f"cmd appops set {PKG} RUN_ANY_IN_BACKGROUND allow")

    # The check-up finds what's in the way, and the button for it helps.
    shell(f"cmd appops set {PKG} REQUEST_INSTALL_PACKAGES deny")
    shell(f"am force-stop {PKG}")
    open_app("-a android.intent.action.VIEW", "-d shoal://checkup")
    wait("the check-up to finish", lambda: any("to look at" in n[0] for n in nodes()))
    if not find("Not allowed to install updates"):
        fail("the check-up missed that installing isn't allowed")
    shot("checkup")
    shell(f"cmd appops set {PKG} REQUEST_INSTALL_PACKAGES allow")
    shell(f"dumpsys deviceidle whitelist +{PKG}")
    tap(find("Check again"))
    wait("the check-up to notice", lambda: find("Allowed to install updates"))
    time.sleep(2)
    shot("checkup_better")

    # Another colour of the icon, which changes after leaving, then the first one again.
    def launcher_icons():
        found = shell(f"cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER {PKG}")
        return re.findall(rf"{re.escape(PKG)}/\.(\w+)", found)
    for label, alias in (("Deep sea", "IconDeep"), ("Reef", "MainActivity")):
        # By the activity's own name, as the icon it's usually opened with may be off.
        shell(f"am start -W -n {PKG}/.CuttleActivity -a android.intent.action.VIEW -d shoal://history")
        time.sleep(3)
        shell("input keyevent BACK")
        time.sleep(1.5)
        # A little further, so it isn't under the navigation bar.
        scroll_to(label)
        shell("input swipe 540 1400 540 1000 400")
        time.sleep(1.5)
        tap(scroll_to(label))
        shot("icons")
        if launcher_icons() == [alias]:
            fail("the icon changed before leaving")
        shell("input keyevent HOME")
        wait(f"only the {label} icon", lambda: launcher_icons() == [alias], 20)
        time.sleep(4)
        shot("icon_changed")
        crashes()

    # Dark, and the hourly check as Android would start it.
    shell("cmd uimode night yes")
    shell(f"am force-stop {PKG}")
    open_app()
    get_home()
    shot("home_dark")

    run_jobs()
    time.sleep(10)
    crashes()
    worker = shell("logcat -d WM-WorkerWrapper:* WM-WorkerFactory:* '*:S'")
    note(worker)
    # The widget's library keeps a job of its own years ahead that isn't meant to run, so only ours counts.
    if re.search(r"Could not (instantiate|create Worker) io\.github\.shoalapps", worker):
        fail("the hourly check couldn't start")

    waits()

    # A new phone: setup installs what's picked there.
    adb("uninstall", NOTES)
    shell(f"pm clear {PKG}")
    shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    shell(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow")
    open_app()

    def offered():
        seen = nodes()
        if button := find("No thanks", seen=seen):
            tap(button)
            return None
        return find("Pick your apps", seen=seen) and find("CuttleNotes", seen=seen)
    tap(wait("setup to offer the apps", offered))
    time.sleep(2)
    shot("picking")
    tap(scroll_to("Install 1 app"))
    finish_install("Install", None)
    shot("picked")

    note(shell("logcat -d -s CuttleApps"))
    note("Everything worked")


def downloads():
    """Leaves a download, looks at its notification, and cancels it there."""
    install("apks/CuttleApps.apk")
    shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    shell(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow")
    open_app()
    get_home()
    offered = wait("CuttleTube to be offered", lambda: find("Install", near="CuttleTube"))
    # Only mobile data can be held back.
    shell("svc wifi disable")
    time.sleep(5)
    tap(offered)

    def under_way():
        seen = nodes()
        # Tapped between two networks, it waits for the next one, then says it's mobile data.
        if button := find("Download", seen=seen) or find("Try again", seen=seen):
            tap(button)
        return any((match := re.match(r"Downloading (\d+)%", n[0])) and int(match.group(1)) >= 15 for n in seen)
    wait("part of CuttleTube", under_way, 120)
    # As good as stopped, so there's time to look at the notification.
    note("Slower network: " + adb("emu", "network", "speed", "8000").strip())
    shell("input keyevent HOME")
    shell("cmd notification cancel_all")
    time.sleep(4)
    shot("away")
    shell("cmd statusbar expand-notifications")
    time.sleep(6)
    if button := find("Expand", near="CuttleTube"):
        tap(button)
    shot("progress")
    note("\n".join(line for line in shell(f"dumpsys notification --noredact | grep 'flags=.*' | grep {PKG}").splitlines()[:5]))
    tap(wait("the Cancel button", lambda: find("Cancel"), 30))
    wait("the download's service to stop", lambda: "DownloadService" not in shell(f"dumpsys activity services {PKG}"), 20)
    shell("cmd statusbar collapse")
    adb("emu", "network", "speed", "full")
    open_app()
    wait("CuttleTube to be offered again", lambda: find("Install", near="CuttleTube"))
    shot("cancelled")
    crashes()
    note("Everything worked")


def old():
    """The oldest Android there is an app for: every screen, and an install with Android's question."""
    install("apks/CuttleApps.apk")
    shell(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow")
    open_app()
    shot("setup")
    get_home()
    wait("CuttleNotes to be offered", lambda: find("Install", near="CuttleNotes"))
    time.sleep(3)
    shot("home")
    for host, words in (("history", "Update history"), ("accounts", "YouTube"), ("changes", "Search every change"), ("checkup", "Check again")):
        shell(f"am force-stop {PKG}")
        open_app("-a android.intent.action.VIEW", f"-d shoal://{host}")
        wait(host, lambda: any(n[0].startswith(words) for n in nodes()))
        time.sleep(3)
        shot(host)
        crashes()
    shell(f"am force-stop {PKG}")
    open_app()
    tap(wait("the settings button", lambda: find("Settings")))
    wait("Settings", lambda: any(n[0].startswith("Install with") for n in nodes()))
    shot("settings")
    for _ in range(4):
        shell("input swipe 540 1700 540 700 400")
        time.sleep(1)
    shot("settings_end")
    crashes()
    shell("input keyevent BACK")
    tap(wait("CuttleNotes in the list", lambda: next((n for n in nodes() if n[0].startswith("CuttleNotes")), None)))
    wait("CuttleNotes' page", lambda: find("Version"))
    time.sleep(2)
    shot("app_page")
    tap(wait("the button to share it", lambda: find("Share")))
    wait("its code", lambda: find("Send the link"))
    shot("share")
    shell("input keyevent BACK")
    time.sleep(1.5)
    tap(wait("its button", lambda: find("Install")))
    asked = False

    def installed():
        nonlocal asked
        if build := build_of(NOTES):
            return build
        seen = nodes()
        if button := find("Download", seen=seen):
            tap(button)
        elif any("Do you want to" in n[0] for n in seen):
            if not asked:
                shot("android_asks")
            asked = True
            if button := next((n for n in seen if n[0].lower() == "install"), None):
                tap(button)
        return None
    note(f"CuttleNotes: None -> {wait('CuttleNotes to install', installed, 240)}")
    wait("its page to say so", lambda: find("Open"))
    shot("installed")
    crashes()
    note("Everything worked")


if __name__ == "__main__":
    part = sys.argv[1] if len(sys.argv) > 1 else "all"
    # A slow emulator's launcher freezes now and then, and Android's message about it covers everything.
    shell("settings put global hide_error_dialogs 1")
    if part == "waits":
        install("apks/CuttleApps.apk")
        waits(screen_off=True)
        note("Everything worked")
    else:
        {"downloads": downloads, "old": old, "all": main}[part]()
