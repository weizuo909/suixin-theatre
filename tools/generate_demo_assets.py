"""Regenerate the original local demo catalogue and media (Pillow and imageio-ffmpeg)."""

import json
import math
from pathlib import Path
import subprocess

from imageio_ffmpeg import get_ffmpeg_exe
from PIL import Image, ImageDraw, ImageFilter


ASSETS = Path(__file__).resolve().parents[1] / "app/src/main/assets"
DEMO = ASSETS / "demo"
POSTERS = (
    ("mist", "SHORT", "雾里来信", "剧情", "一封寄错地址的信，在薄雾中找到了真正的收信人。"),
    ("harbor", "SHORT", "港口的回声", "悬疑", "旧码头的广播每天响起，却没人知道是谁在说话。"),
    ("sun", "SHORT", "等风停一会儿", "爱情", "两位旅人在海边借了一把伞，决定等风小一点再出发。"),
    ("blue", "SHORT", "蓝色车票", "都市", "一张没有终点的旧车票，让末班车司机想起一段旅程。"),
    ("hill", "SHORT", "山间慢递", "剧情", "年轻的邮差沿着山道，把春天的第一封信送到村里。"),
    ("rain", "SHORT", "雨后电影院", "喜剧", "停业的小影院重新亮灯，观众却带着各自的椅子来了。"),
    ("paper", "SHORT", "纸灯笼", "古装", "灯会前夜，一位手艺人把未说完的心事藏进了灯影。"),
    ("route", "SERIES", "去海边的那条路", "剧情", "从山城到海边，一群陌生人逐渐熟悉彼此的故事。"),
    ("island", "SERIES", "小岛气象站", "悬疑", "实习观测员接到一份比天气预报更早抵达的海雾记录。"),
    ("first", "SERIES", "第一盏灯", "家庭", "每天最早开门的老铺子，见证了街坊们一次次告别和归来。"),
    ("field", "MOVIE", "原野的蓝调", "剧情", "一段寻找废弃铁路的旅程，也是一段关于重新出发的练习。"),
    ("star", "MOVIE", "繁星归港", "科幻", "一位星图绘制员发现，自己记忆中的港口从未离开。"),
    ("river", "MOVIE", "河面有信", "纪录", "沿河而行，从晨光到薄暮，观察一座小镇如何醒来。"),
    ("brief", "NEWS", "山间简报", "今日要闻", "原创演示节目，用于体验目录日期筛选和节目回看。"),
    ("sky", "NEWS", "云层观测", "深度报道", "原创演示节目，用于体验资讯目录。"),
)
PALETTES = (
    ("#0d1b3c", "#367f9e", "#7bddda"),
    ("#1a1f44", "#655895", "#f5a7a1"),
    ("#23213d", "#b5756f", "#ffce91"),
    ("#092638", "#2f767c", "#b2d6b2"),
    ("#151734", "#4363a8", "#a7c9ff"),
    ("#272743", "#8b637f", "#f6c2a7"),
)


def rgb(color):
    return tuple(bytes.fromhex(color[1:]))


def landscape(width, height, index):
    base, mist, moon = map(rgb, PALETTES[index % len(PALETTES)])
    image = Image.new("RGB", (width, height))
    draw = ImageDraw.Draw(image)
    for y in range(height):
        weight = math.sin(math.pi * y / height) ** 1.6 * 0.68
        color = tuple(round(a + (b - a) * weight) for a, b in zip(base, mist))
        draw.line((0, y, width, y), fill=color)
    center_x, center_y = width * (0.28 + 0.2 * (index % 3)), height * (0.28 + 0.03 * (index % 2))
    radius = min(width, height) * (0.07 + 0.018 * (index % 3))
    halo = Image.new("RGBA", image.size)
    ImageDraw.Draw(halo).ellipse((center_x-radius, center_y-radius, center_x+radius, center_y+radius),
                                 fill=(*moon, 200))
    image.paste(halo.filter(ImageFilter.GaussianBlur(radius/1.6)),
                mask=halo.getchannel("A").filter(ImageFilter.GaussianBlur(radius/1.6)))
    draw.ellipse((center_x-radius, center_y-radius, center_x+radius, center_y+radius), fill=moon)
    for layer in range(5):
        points = []
        for x in range(0, width + 4, 4):
            phase = x / width * math.tau
            y = (0.56 + layer * 0.075 + 0.075 * math.sin(phase * 1.25 + layer + index * 0.7)
                 + 0.035 * math.sin(phase * 3.2 + layer * 1.2)
                 + 0.014 * math.sin(phase * 7.6 + index))
            points.append((x, round(y * height)))
        weight = 0.50 - layer * 0.085
        shade = tuple(round(a + (b - a) * weight) for a, b in zip(base, mist))
        draw.polygon(points + [(width, height), (0, height)], fill=shade)
    return image


def make_clip(name, size, number, tone):
    width, height = size
    temporary = DEMO / f".{name}.png"
    landscape(width, height, number).save(temporary)
    try:
        subprocess.run([
            get_ffmpeg_exe(), "-hide_banner", "-loglevel", "error", "-y", "-i", str(temporary),
            "-f", "lavfi", "-i", f"sine=frequency={tone}:sample_rate=48000",
            "-vf", f"zoompan=z='1+0.00018*on':x='iw/2-iw/zoom/2':"
            f"y='ih/2-ih/zoom/2':d=360:s={width}x{height}:fps=24",
            "-af", "volume=0.15,afade=t=in:d=1.6,afade=t=out:st=13.2:d=1.8",
            "-t", "15", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-preset", "fast", "-crf", "23",
            "-c:a", "aac", "-b:a", "80k", "-movflags", "+faststart", str(DEMO / f"{name}.mp4"),
        ], check=True)
    finally:
        temporary.unlink()


def main():
    DEMO.mkdir(parents=True, exist_ok=True)
    items = []
    for index, (slug, kind, title, genre, intro) in enumerate(POSTERS):
        landscape(360, 528, index).save(DEMO / f"{slug}.jpg", quality=86, optimize=True)
        vertical = kind == "SHORT" and index % 3 != 2
        clip = "portrait" if vertical else "mountains"
        episodes = [f"asset:///demo/{clip}.mp4"]
        if kind in ("SHORT", "SERIES"):
            episodes.append(f"asset:///demo/{'portrait' if vertical else 'dusk'}.mp4")
        items.append({
            "source_item_id": slug, "content_kind": kind, "series_name": title,
            "series_cover": f"file:///android_asset/demo/{slug}.jpg",
            "series_backdrop": "file:///android_asset/demo/backdrop.jpg",
            "series_intro": intro, "series_area": "中国大陆", "series_year": "2026",
            "series_genres": [genre], "updated_at": 1795990000000 - index,
            "orientation": "portrait" if vertical else "landscape",
            "vid_list": episodes, "episode_cnt": len(episodes),
            "episode_summary": "原创演示短片" if kind != "NEWS" else "原创演示节目",
        })
    landscape(960, 540, 0).save(DEMO / "backdrop.jpg", quality=88, optimize=True)
    (DEMO / "catalog.json").write_text(json.dumps(items, ensure_ascii=False, indent=2) + "\n",
                                       encoding="utf-8")
    (ASSETS / "live-channels.m3u").write_text(
        '#EXTM3U\n#EXTINF:-1 group-title="风景",海岸放映\nasset:///demo/dusk.mp4\n'
        '#EXTINF:-1 group-title="简报",山间简报\nasset:///demo/mountains.mp4\n', encoding="utf-8")
    make_clip("mountains", (768, 432), 0, 196)
    make_clip("dusk", (768, 432), 2, 247)
    make_clip("portrait", (432, 768), 3, 220)


if __name__ == "__main__":
    main()
