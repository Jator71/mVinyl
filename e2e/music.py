"""Makes a small music library of tones, with made-up names, covers and lyrics: python music.py <folder>"""
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image, ImageDraw

LIBRARY = [
    ("The Paper Lanterns", [(2004, "Harbour Lights", 6, "mp3"), (2009, "Tin Roof Weather", 5, "mp3"), (2015, "Slow Ferry", 4, "flac")]),
    ("Marlow & Finch", [(1998, "Copper Wire", 5, "mp3"), (2002, "Every Second Sunday", 5, "m4a")]),
    ("Ada Quill", [(2018, "Northern Static", 6, "mp3"), (2021, "Glass Orchard", 5, "flac")]),
    ("Cobalt Avenue", [(1987, "Night Bus", 7, "mp3")]),
    ("Ølund", [(2011, "Fjord Radio", 4, "mp3")]),
    ("Various Artists", [(1999, "Summer Compilation", 5, "mp3")]),
]
WORDS = "Glass River Morning Paper Slow Radio Ember North Lantern Window Harbour Static Copper Garden Winter Signal Silver Avenue Quiet Engine".split()
COLORS = [("#F5B82E", "#0B1A33"), ("#22D3EE", "#16325C"), ("#E4572E", "#2E1F27"), ("#2F6FED", "#F5F8FC"), ("#76B041", "#17301C"),
          ("#B388EB", "#22143A"), ("#F28482", "#3D405B"), ("#84A59D", "#1F2D2B"), ("#F6BD60", "#5F0F40"), ("#22C55E", "#0B1A33")]
LYRICS = ["The harbour lights are coming on", "One by one across the bay", "I count them like the hours gone", "Until the ferry sails away", "",
          "Keep a light for me", "Keep a light for me"]


def cover(path: Path, n: int) -> None:
    back, front = COLORS[n % 10]
    image = Image.new("RGB", (900, 900), back)
    draw = ImageDraw.Draw(image)
    for k in range(6):
        if n % 3 == 0:
            draw.ellipse([100 + k * 60, 100 + k * 60, 800 - k * 60, 800 - k * 60], outline=front, width=14)
        elif n % 3 == 1:
            draw.rectangle([k * 150 + 30, 900 - (k * n * 37 % 700 + 150), k * 150 + 110, 900], fill=front)
        else:
            draw.polygon([(450, 80 + k * 70), (820 - k * 40, 800), (80 + k * 40, 800)], outline=front, width=12)
    image.save(path, quality=88)


def main(folder: Path) -> None:
    jobs = []
    n = 0
    for artist, albums in LIBRARY:
        for year, album, count, kind in albums:
            n += 1
            place = folder / ("Compilation" if artist == "Various Artists" else artist) / f"{year} - {album}"
            place.mkdir(parents=True, exist_ok=True)
            cover(place / "cover.jpg", n)
            for t in range(1, count + 1):
                title = f"{WORDS[(n * 7 + t * 3) % 20]} {WORDS[(n * 5 + t * 7 + 1) % 20]}"
                by = LIBRARY[t % 5][0] if artist == "Various Artists" else artist
                file = place / f"{t:02d} - {title}.{kind}"
                tags = dict(title=title, artist=by, album_artist=artist, album=album, date=year, track=f"{t}/{count}")
                # The first song played is looked at for a while, on an emulator that can be slow.
                seconds = 90 if album == "Harbour Lights" and t == 1 else 20 + t * 3
                jobs.append(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", f"sine=f={220 + n * 20 + t * 30}:d={seconds}", "-ac", "2",
                             *([] if kind == "flac" else ["-b:a", "128k"]), *[x for key, value in tags.items() for x in ("-metadata", f"{key}={value}")], str(file)])
                if album == "Harbour Lights" and t < 4:  # two with times, one without
                    lines = [f"[00:{2 + i * 3:02d}.50]{line}" if t < 3 else line for i, line in enumerate(LYRICS)]
                    file.with_suffix(".lrc" if t < 3 else ".txt").write_text("\n".join(lines))
    with ThreadPoolExecutor(4) as pool:
        list(pool.map(lambda job: subprocess.run(job, check=True), jobs))


main(Path(sys.argv[1]))
