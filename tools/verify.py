"""Check this unofficial Starsector fork and, optionally, its release ZIP offline."""
import argparse
import csv
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
from zipfile import BadZipFile, ZipFile


ROOT = Path(__file__).resolve().parents[1]


def require(condition, message):
    if not condition:
        raise ValueError(message)


def read(path):
    return (ROOT / path).read_text(encoding="utf-8-sig")


def check_jar(jar_path, plugin):
    with ZipFile(ROOT / jar_path) as jar:
        require(jar.testzip() is None, "Corrupt runtime JAR")
        names = [n for n in jar.namelist() if n.endswith(".class")]
        require(plugin.replace(".", "/") + ".class" in names, "Missing mod plugin")
        require(len(names) == len(set(names)), "Duplicate classes")
        for name in names:
            require(not name.startswith("xcore/"), "Keep xCORE out of the mod JAR")
            with jar.open(name) as stream:
                header = stream.read(8)
            require(header[:4] == b"\xca\xfe\xba\xbe" and
                    int.from_bytes(header[6:8], "big") == 61, f"Invalid class {name}")
        return len(names)


def check_package(path, asset, files):
    require(path.name == asset, "Incorrect ZIP name for the version checker")
    sums = path.with_name("SHA256SUMS.txt")
    expected = hashlib.sha256(path.read_bytes()).hexdigest() + "  " + asset
    require(sums.read_text(encoding="utf-8").strip() == expected, "Checksum mismatch")
    with ZipFile(path) as package:
        names = package.namelist()
        require(names and package.testzip() is None, "Empty or corrupt ZIP")
        require(len(names) == len({n.casefold() for n in names}), "Duplicate ZIP entries")
        folder = names[0].split("/")[0]
        for name in names:
            require(folder and name.startswith(folder + "/") and "\\" not in name
                    and ".." not in PurePosixPath(name).parts and ":" not in name, "Invalid ZIP path")
        require(folder == "Quality Captains", "Incorrect installation folder")
        require(set(names) == {folder + "/" + item for item in files}, "Unexpected ZIP contents")
        for item in files:
            archive = package.read(folder + "/" + item)
            checkout = (ROOT / item).read_bytes()
            if not item.endswith((".jar", ".png")):
                # git archive and the checkout can have different line endings.
                archive = archive.replace(b"\r\n", b"\n")
                checkout = checkout.replace(b"\r\n", b"\n")
            require(archive == checkout, f"Different release file {item}")
        require(b"Unofficial fork" in package.read(folder + "/README.md"), "Missing fork credit")


def active_ids(path):
    with path.open(encoding="utf-8-sig", newline="") as src:
        return {row["id"] for row in csv.DictReader(src) if row["id"] and not row["id"].startswith("#")}


def check_skills(info, jar_path):
    skills = ROOT / "data/characters/skills"
    ids = active_ids(skills / "skill_data.csv")
    presets = sorted(ROOT.glob("Optional */data/characters/skills/skill_data.csv"))
    require(len(presets) == 3 and all(active_ids(f) == ids for f in presets), "Inconsistent optional skills")
    active = {skills / (key + ".skill") for key in ids if not key.startswith("aptitude_")}
    active.update(ROOT / name for name in info["replace"])
    active.add(ROOT / "data/config/settings.json")
    with ZipFile(ROOT / jar_path) as jar:
        names = set(jar.namelist())
        for path in sorted(active):
            text = path.read_text(encoding="utf-8-sig")
            for line in text.splitlines():
                for script in re.findall(r'"(dal[.][^"]+)"', line.split("#", 1)[0]):
                    require(script.replace(".", "/") + ".class" in names, f"{path.name} needs {script}")
    return len(ids)


def release_files():
    files = {"mod_info.json", "README.md", "changelog.md", "qc.version", "LICENSE", "jars/Captains.jar"}
    for folder in ["data", "graphics", "src", "tests", "tools", *ROOT.glob("Optional *")]:
        for path in (ROOT / folder).rglob("*"):
            if not path.is_file() or path.suffix not in {".java", ".py", ".json", ".skill", ".csv", ".png"}:
                continue
            require(not path.is_symlink() and ROOT in path.resolve().parents, "Unexpected external file")
            files.add(path.relative_to(ROOT).as_posix())
    return sorted(files)


def verify(package):
    info = json.loads(read("mod_info.json"))
    sidecars = list(ROOT.glob("*.version"))
    require(len(sidecars) == 1, "Expected one version file")
    side = sidecars[0].name
    data = json.loads(read(side))
    version = ".".join(str(data["modVersion"][k]) for k in ("major", "minor", "patch"))
    require(version == info["version"], "Version mismatch")
    require(info["id"] == "QualityCaptains" and info["jars"] == ["jars/Captains.jar"], "Changed mod identity")
    require(info["gameVersion"] == "0.98.5a-RC10", "Wrong Starsector target")
    settings = json.loads(read("data/config/settings.json"))
    require(settings.get("playerMaxLevel") == 30, "Expected player level cap of 30")
    require(not {"officerMaxLevel", "officerMercMaxLevel", "skillPointsPerLevel",
                 "storyPointsPerLevel"}.intersection(settings), "Unexpected progression override")
    require(version in read("changelog.md"), "Missing changelog entry")
    csv = "data/config/version/version_files.csv"
    require(side in read(csv).splitlines(), "Wrong version file registration")
    match = re.fullmatch(r"https://raw\.githubusercontent\.com/mordzerat/([\w.-]+)/main/"
                         + re.escape(side), data["masterVersionFile"])
    require(match, "Expected this fork's main version URL")
    repo = match.group(1)
    require(repo == "QualityCaptains", "Incorrect fork")
    require(data["changelogURL"] == data["masterVersionFile"].rsplit("/", 1)[0] + "/changelog.md",
            "Incorrect changelog URL")
    url = f"https://github.com/mordzerat/{repo}"
    asset = data["directDownloadURL"].split("/")[-1]
    require(asset.endswith(".zip") and data["directDownloadURL"] == f"{url}/releases/latest/download/{asset}",
            "Incorrect direct download URL")
    docs = read("README.md")
    require("Unofficial fork" in info["description"] and "Unofficial fork" in docs
            and f"https://github.com/Dal-041/{repo}" in docs, "Missing fork or original author credit")
    require(f"{url}/releases/download/v{version}/{asset}" in docs
            and info["gameVersion"] in docs, "Stale installation instructions")
    require(len(info["jars"]) == 1, "Expected one runtime JAR")
    jar = info["jars"][0]
    require(re.fullmatch(r"jars/[\w.-]+\.jar", jar), "Invalid JAR path")
    count = check_jar(jar, info["modPlugin"])
    skills = check_skills(info, jar)
    if package:
        check_package(package, asset, release_files())
    print(f"PASS {repo} v{version} ({count} classes, {skills} active skill and aptitude IDs)")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zip", type=Path, nargs="?", help="Release ZIP beside SHA256SUMS.txt")
    try:
        verify(parser.parse_args().zip)
    except (BadZipFile, OSError, ValueError, TypeError, KeyError) as error:
        parser.exit(1, f"FAIL {error}\n")
