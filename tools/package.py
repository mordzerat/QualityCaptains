"""Build a complete Quality Captains ZIP from the checked-in files and verify it."""
import hashlib
import subprocess
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from verify import ROOT, release_files, require, verify


def main():
    verify(None)
    files = release_files()
    tracked = set(subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT).decode("utf-8").split("\0"))
    require(set(files) <= tracked, "Stage new source, tools and mod files before packaging")
    subprocess.run(["git", "diff", "--quiet", "--", *files], cwd=ROOT, check=True)
    dest = ROOT / "build"
    dest.mkdir(exist_ok=True)
    path = dest / "Quality.Captains.zip"
    with ZipFile(path, "w") as archive:
        for name in files:
            data = (ROOT / name).read_bytes()
            if not name.endswith((".png", ".jar")):
                data = data.replace(b"\r\n", b"\n")
            archive.writestr(ZipInfo("Quality Captains/" + name), data,
                             compress_type=ZIP_DEFLATED, compresslevel=9)
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    (dest / "SHA256SUMS.txt").write_bytes(f"{digest}  {path.name}\n".encode("ascii"))
    verify(path)
    print(f"Verified {path.name}, {len(files)} files, SHA-256 {digest}")


if __name__ == "__main__":
    main()
