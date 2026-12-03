"""Check a live short-drama regression on the signed APK in the CI emulator."""

import re
import subprocess
import time
from xml.etree import ElementTree

SCREEN = "/sdcard/suixin-release-check.xml"
TITLE = "初见玫瑰"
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


def playing(text, _label):
    match = PLAYBACK_CLOCK.match(text)
    return match is not None and all(
        any(int(part) > 0 for part in clock.split(":")) for clock in match.groups()
    )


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
    tap("拾光选项", lambda text, label: text == "拾光")
    tap(TITLE, lambda text, label: label.startswith(TITLE + "，"))
    start = lambda text, label: text == "从头播放"
    try:
        tap("从头播放", start, seconds=6)
    except RuntimeError:
        width, height = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])
        x = str(width // 2)
        adb("shell", "input", "swipe", x, str(height * 3 // 4), x, str(height // 3), "400")
        tap("从头播放", start)
    wait_for(f"{TITLE} public playback clock to advance", playing, seconds=60)
    print(f"{TITLE}: public video loaded and playback position advanced", flush=True)


if __name__ == "__main__":
    main()
