"""Compile and test Quality Captains against a Mikohime Starsector installation."""
import argparse
import csv
import json
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parents[1]
TARGET = "0.98.5a-RC10"


def unique(items, label):
    paths = list(items)
    if len(paths) != 1:
        raise SystemExit(f"Expected one {label}, found {len(paths)}")
    return paths[0]


def build(game, jdk):
    core = game / "starsector-core"
    mods = game / "mods"
    bin_dir = (jdk or unique(game.glob("jdk-28*"), "Mikohime JDK")) / "bin"
    java, javac = (bin_dir / (name + (".exe" if os.name == "nt" else "")) for name in ("java", "javac"))
    lines = (game / "Miko_Simple.txt").read_text(encoding="utf-8-sig").splitlines()
    miko = next(line.split(None, 1)[1] for line in lines if line.startswith("-classpath "))
    libraries = [(core / name).resolve() for name in miko.split(";") if name]
    for name in ("LazyLib.jar", "LunaLib.jar", "ExerelinCore.jar"):
        jar = unique(mods.glob("*/jars/" + name), name)
        libraries.append(jar)
        if name == "LazyLib.jar":
            libraries.append(jar.parent / "internal/Kotlin-Runtime.jar")
    xcore = unique(mods.glob("*/jars/xCORE.jar"), "xCORE.jar")

    def cp(paths):
        return os.pathsep.join(map(str, paths))

    def compile_sources(source, out, deps, extra_sources=()):
        files = [*sorted((ROOT / source).rglob("*.java")), *extra_sources]
        params = ["--release", "17", "-proc:none", "-encoding", "UTF-8",
                  "-d", str(out), "-classpath", cp(deps), *map(str, files)]
        args = work / "javac.args"
        args.write_text("\n".join('"' + p.replace("\\", "/") + '"' for p in params), encoding="utf-8")
        subprocess.run([javac, "-J-XX:ActiveProcessorCount=4", "@" + str(args)], check=True)
        print(f"Compiled {len(files)} files from {source}", flush=True)

    subprocess.run([javac, "-version"], check=True)
    (ROOT / "build").mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=ROOT / "build") as folder:
        work = Path(folder)
        out = work / "classes"
        compile_sources("src", out, [*libraries, xcore])
        jar = work / "Captains.jar"
        files = sorted(out.rglob("*.class"))
        with ZipFile(jar, "w") as dest:
            for f in files:
                name = f.relative_to(out).as_posix()
                if not name.startswith("dal/"):
                    raise SystemExit(f"Unexpected class {name}")
                dest.writestr(ZipInfo(name), f.read_bytes(), compress_type=ZIP_DEFLATED, compresslevel=9)
        tests = sorted((ROOT / "tests").rglob("*Test.java"))
        if tests:
            levelup = core / "data/scripts/plugins/LevelupPluginImpl.java"
            compile_sources("tests", work / "tests", [jar, *libraries, xcore], [levelup])
            fixture = work / "settings.json"
            with (ROOT / "data/config/LunaSettings.csv").open(encoding="utf-8-sig", newline="") as f:
                fixture.write_text(json.dumps(list(csv.DictReader(f))), encoding="utf-8")
            for enabled in (False, True):
                runtime = cp([work / "tests", jar, *libraries, *([xcore] if enabled else [])])
                for test in tests:
                    name = ".".join(test.relative_to(ROOT / "tests").with_suffix("").parts)
                    subprocess.run([java, "-ea", "-XX:ActiveProcessorCount=4", "-Djava.awt.headless=true",
                                    "-cp", runtime, name, str(jar), TARGET, str(enabled).lower(),
                                    str(fixture), str(ROOT / "data/config/settings.json")], check=True)
        jar.replace(ROOT / "jars/Captains.jar")
        print(f"Built {len(files)} Java 17 classes for Starsector {TARGET}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("game", type=Path)
    parser.add_argument("--jdk", type=Path)
    args = parser.parse_args()
    build(args.game.resolve(), args.jdk.resolve() if args.jdk else None)
