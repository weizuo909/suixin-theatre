"""Prepare optional offline speech resources from their upstream release."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import tarfile
import tempfile
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]
FILES = {
    "app/libs/sherpa-onnx-1.13.8.aar",
    "app/src/main/assets/voice/model.int8.onnx",
    "app/src/main/assets/voice/tokens.txt",
    "app/src/main/assets/voice/silero_vad.onnx",
}


def matches(source, entry):
    if not source.is_file() or source.stat().st_size != entry["bytes"]:
        return False
    with source.open("rb") as file:
        return hashlib.file_digest(file, "sha256").hexdigest() == entry["sha256"]


def fetch(url, path):
    with urlopen(url, timeout=45) as response, path.open("wb") as out:
        shutil.copyfileobj(response, out)


def install(entry, candidate):
    target = ROOT / entry["path"]
    if not matches(candidate, entry):
        raise ValueError(f"Checksum mismatch: {target.name}")
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=target.parent, delete=False) as stage:
        pending = Path(stage.name)
    try:
        shutil.copyfile(candidate, pending)
        pending.replace(target)
    finally:
        pending.unlink(missing_ok=True)
    print(f"Ready: {target.name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", type=Path, help="Reuse a downloaded upstream SenseVoice archive")
    args = parser.parse_args()
    lock = json.loads((ROOT / "third_party/voice-resources.lock.json").read_text(encoding="utf-8"))
    entries = {record["path"]: record for record in lock if record["path"] in FILES}
    if entries.keys() != FILES:
        raise ValueError("Incomplete voice resource lock")
    missing = [record for path, record in entries.items() if not matches(ROOT / path, record)]
    with tempfile.TemporaryDirectory(prefix="suixin-voice-") as temporary:
        directory = Path(temporary)
        needs_archive = [entry for entry in missing if entry["url"].endswith(".tar.bz2")]
        if needs_archive:
            source = args.archive or directory / "sensevoice.tar.bz2"
            if args.archive is None:
                fetch(needs_archive[0]["url"], source)
            with tarfile.open(source, "r:bz2") as archive:
                for entry in needs_archive:
                    name = Path(entry["path"]).name
                    members = [m for m in archive.getmembers() if m.isfile() and Path(m.name).name == name]
                    if len(members) != 1 or members[0].size != entry["bytes"]:
                        raise ValueError(f"Unexpected archive member: {name}")
                    candidate = directory / name
                    with archive.extractfile(members[0]) as file, candidate.open("wb") as out:
                        shutil.copyfileobj(file, out)
                    install(entry, candidate)
        for entry in missing:
            if entry not in needs_archive:
                candidate = directory / Path(entry["path"]).name
                fetch(entry["url"], candidate)
                install(entry, candidate)
    print("Optional voice resources verified.")


if __name__ == "__main__":
    main()
