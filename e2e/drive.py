"""
Uses the app on an emulator as a person would, with Jellyfin on this computer's port 8096 (see jellyfin.py), and saves
pictures of every screen: python drive.py <apk> <folder for the pictures>
"""
import json
import re
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

import uiautomator2

APP = "com.msuite.mvinyl"
apk, pictures = sys.argv[1], Path(sys.argv[2])
pictures.mkdir(parents=True, exist_ok=True)


def adb(*args: str) -> str:
    return subprocess.run(["adb", *args], check=True, capture_output=True, encoding="utf-8", errors="replace").stdout


adb("install", "-r", apk)
phone = uiautomator2.connect()
number = 0


def picture(name: str) -> None:
    global number
    number += 1
    time.sleep(1.5)  # animations and covers
    phone.screenshot(str(pictures / f"{number:02d}-{name}.png"))
    print("picture", name, flush=True)


def tell() -> None:
    """What is on the screen, for the log."""
    print(phone.app_current(), playing())
    for node in re.findall(r"<node [^>]*>", phone.dump_hierarchy()):
        words = re.findall(r' (?:text|content-desc|hint)="([^"]+)"', node)
        if words:
            print("  ", re.search(r'class="([^"]*)"', node).group(1).split(".")[-1], words)
    log = [line for line in adb("logcat", "-d", "-v", "brief").splitlines() if re.search(r"ExoPlayer|AndroidRuntime|AudioTrack|AudioFlinger|MediaCodec", line)]
    print("\n".join(log[-60:]))


def find(text: str, seconds: float = 20):
    """Something with this text, or with this description for a screen reader."""
    end = time.time() + seconds
    while time.time() < end:
        for item in (phone(text=text), phone(description=text)):
            if item.exists:
                return item
        time.sleep(0.3)
    picture("missing")
    tell()
    raise AssertionError(f"“{text}” isn't on the screen")


def tap(text: str) -> None:
    # Between finding and pressing it, the page can still move.
    for _ in range(5):
        if find(text).click_exists():
            return
    raise AssertionError(f"“{text}” can't be pressed")


def hide_keyboard() -> None:
    # Without a keyboard this would leave the page.
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        phone.press("back")
        time.sleep(1)


def open_player() -> None:
    """Taps the song at the bottom. Its name can also be in a list above."""
    find("Next song")
    time.sleep(1)

    def opened():
        if phone(description="Queue").exists:
            return True
        at = [item["bounds"] for item in phone(text=playing()[1]).info_list()]
        if at:
            lowest = max(at, key=lambda bounds: bounds["bottom"])
            phone.click((lowest["left"] + lowest["right"]) // 2, (lowest["top"] + lowest["bottom"]) // 2)
            time.sleep(2)
        return phone(description="Queue").exists

    wait("the player opens", opened)


def playing():
    """The state and the song, as the system sees them, so as on the lock screen."""
    said = adb("shell", "dumpsys", "media_session")
    part = said[said.index(f"package={APP}"):] if f"package={APP}" in said else ""
    state = re.search(r"state=PlaybackState \{state=(\w+)", part)
    song = re.search(r"description=(.*?), ", part)
    return (state.group(1) if state else "", song.group(1) if song else "")


def wait(what: str, ready, seconds: float = 30):
    end = time.time() + seconds
    while time.time() < end:
        if value := ready():
            return value
        time.sleep(0.5)
    picture("failed")
    tell()
    raise AssertionError(f"{what}: {playing()}")


is_on = lambda: playing()[0].startswith("PLAYING")


def on_server():
    """What Jellyfin's dashboard says that mVinyl is playing."""
    request = urllib.request.Request("http://localhost:8096/Sessions", headers={"Authorization": f'MediaBrowser Token="{Path("jellyfin.token").read_text()}"'})
    sessions = json.load(urllib.request.urlopen(request, timeout=20))
    return next((s["NowPlayingItem"]["Name"] for s in sessions if s["Client"] == "mVinyl" and s.get("NowPlayingItem")), None)


def run() -> None:
    adb("shell", "am", "start", "-W", "-n", f"{APP}/.MainActivity")
    fields = phone(className="android.widget.EditText")
    if not fields.wait(timeout=60):
        tell()
        raise AssertionError("The app didn't start")
    picture("sign-in")
    tell()
    for i, text in enumerate(("10.0.2.2:8096", "demo", "wrong")):
        fields[i].set_text(text)
    hide_keyboard()
    tap("Sign in")
    find("The name or password is wrong.")
    fields[2].set_text("demo")
    hide_keyboard()
    tap("Sign in")
    find("Ada Quill")
    picture("artists")

    tap("Albums")
    find("Copper Wire")
    picture("albums")
    tap("Playlists")
    find("Road trip")
    picture("playlists")
    tap("Road trip")
    find("Play")
    picture("playlist")
    phone.press("back")

    # An artist, album by album.
    tap("Artists")
    tap("The Paper Lanterns")
    find("Slow Ferry")
    picture("artist")
    tap("Harbour Lights")
    find("Harbour Garden")
    picture("album")
    tap("Play")
    wait("plays", is_on)
    assert playing()[1] == "Harbour Garden", playing()
    wait("the server knows", lambda: on_server() == "Harbour Garden")
    open_player()
    find("Lyrics")
    time.sleep(3)
    picture("playing")
    tap("Lyrics")
    find("One by one across the bay")
    picture("lyrics")
    tap("Lyrics")

    tap("Next song")
    wait("goes on to the next", lambda: playing()[1] == "Garden Glass")
    tap("Repeat is off")
    tap("Repeats everything")
    tap("Repeats this song")
    find("Repeat is off")
    tap("Random is off")
    find("Random is on")
    tap("Queue")
    picture("queue")
    phone.press("back")
    tap("Random is on")

    # Goes on by itself, with the app away and the screen off. Repeating, because random may have led to the last song.
    tap("Repeat is off")
    find("Repeats everything")
    before = playing()[1]
    phone.press("home")
    phone.screen_off()
    wait("goes on in the background", lambda: is_on() and playing()[1] != before, 120)
    phone.screen_on()
    phone.swipe_ext("up")
    wait("the server follows", lambda: on_server() == playing()[1])
    phone.open_notification()
    time.sleep(2)
    picture("notification")
    phone.press("back")

    # The switches.
    adb("shell", "am", "start", "-W", "-n", f"{APP}/.MainActivity")
    time.sleep(1)
    phone(description="Close").click_exists()
    # The page under the player only counts once the player has slid away, so wait for either button.
    end = time.time() + 30
    while time.time() < end and not phone(description="Settings").exists:
        phone(description="Back").click_exists()
        time.sleep(1)
    tap("Settings")
    tap("Show a 45 in place of the cover")
    tap("Sound of a record")
    picture("settings")
    tap("Back")
    tap("Play everything at random")
    wait("plays at random", is_on)
    time.sleep(2)
    open_player()
    find("Random is on")
    picture("single")
    time.sleep(3)
    assert is_on(), playing()
    tap("Pause")
    wait("pauses", lambda: playing()[0].startswith("PAUSED"))
    song = playing()[1]
    tap("Close")

    tap("Search")
    phone(className="android.widget.EditText").set_text("harbour")
    find("Harbour Lights")
    hide_keyboard()
    picture("search")

    # After Android has closed the app, the last queue is still there.
    adb("shell", "am", "force-stop", APP)
    adb("shell", "am", "start", "-W", "-n", f"{APP}/.MainActivity")
    find(song)
    tap("Play")
    wait("plays the last queue", lambda: is_on() and playing()[1] == song)

    # A tablet on its side.
    adb("shell", "wm", "size", "2560x1600")
    adb("shell", "wm", "density", "320")
    time.sleep(4)
    adb("shell", "am", "start", "-W", "-n", f"{APP}/.MainActivity")
    tap("Albums")
    find("Copper Wire")
    picture("tablet-albums")
    wait("still there", lambda: playing()[1])
    open_player()
    find("Lyrics")
    picture("tablet-playing")


try:
    run()
finally:
    log = adb("logcat", "-d", "-b", "main,crash", "-v", "brief")
    (pictures / "logcat.txt").write_text("\n".join(line for line in log.splitlines() if re.search(r"AndroidRuntime|ExoPlayer|MediaSession|mvinyl", line)))
assert "FATAL EXCEPTION" not in log, "The app crashed, see logcat.txt"
print("Everything works.")
