"""Check a live short-drama regression on the signed APK in the CI emulator."""

import re
import subprocess
import time
from xml.etree import ElementTree

SCREEN = "/sdcard/suixin-release-check.xml"
PLAYBACK_CLOCK = re.compile(r"(\d+:\d+(?::\d+)?) / (\d+:\d+(?::\d+)?)")


def adb(*args):
    return subprocess.run(
        ["adb", *args], check=True, capture_output=True, text=True, encoding="utf-8", timeout=20
    ).stdout


def wait_for(description, matches, seconds=45):
    deadline = time.monotonic() + seconds
    labels = []
    while time.monotonic() < deadline:
        try:
            adb("shell", "uiautomator", "dump", SCREEN)
            xml = adb("exec-out", "cat", SCREEN)
            nodes = ElementTree.fromstring(xml).iter("node")
            labels = []
            for node in nodes:
                text = node.get("text", "").strip()
                label = node.get("content-desc", "").strip()
                if text or label:
                    labels.append(text or label)
                if node.get("enabled") == "true" and matches(text, label):
                    return node
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, ElementTree.ParseError):
            pass
        time.sleep(0.5)
    raise RuntimeError(f"Did not observe {description}. Screen labels: {labels[:30]}")


def tap(description, matches, seconds=45):
    node = wait_for(description, matches, seconds)
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))


def clock_past(text, seconds):
    match = PLAYBACK_CLOCK.match(text)
    if not match:
        return False
    position = 0
    for part in match.group(1).split(":"):
        position = position * 60 + int(part)
    return position > seconds


def main():
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    adb("shell", "wm", "dismiss-keyguard")
    adb("shell", "settings", "put", "secure", "immersive_mode_confirmations", "confirmed")
    adb("shell", "am", "start", "-W", "-n",
        "io.github.weizuo909.suixintheatre/.MainActivity")
    tap("短剧标签", lambda text, label: label == "短剧")
    tap("来源筛选", lambda text, label: text.startswith("来源"))
    tap("星河选项", lambda text, label: text == "星河")
    wait_for("星河目录卡片", lambda text, label: "，当前可播 " in label)
    print("Hema catalogue loaded over HTTPS", flush=True)

    tap("当前星河来源", lambda text, label: text.startswith("星河") and "▾" in text)
    tap("暴风选项", lambda text, label: text == "暴风")
    tap("暴风短剧", lambda text, label: re.search(r"，已更新 [1-9]\d* 集$", label))
    start = lambda text, label: text == "从头播放"
    try:
        tap("从头播放", start, seconds=6)
    except RuntimeError:
        width, height = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])
        x = str(width // 2)
        adb("shell", "input", "swipe", x, str(height * 3 // 4), x, str(height // 3), "400")
        tap("从头播放", start)
    wait_for("episode playback clock", lambda text, _: clock_past(text, 0), seconds=60)
    time.sleep(11)
    # Reveal fullscreen controls without completing a tap (which would pause playback).
    for attempt in range(4):
        adb("shell", "input", "motionevent", "DOWN", "100", "100")
        adb("shell", "input", "motionevent", "CANCEL", "100", "100")
        try:
            wait_for("episode playback past 10 seconds", lambda text, _: clock_past(text, 10), seconds=5)
            break
        except RuntimeError:
            if attempt == 3:
                raise
    print("Baofeng short drama played beyond the preview boundary", flush=True)


if __name__ == "__main__":
    main()
