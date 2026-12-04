#!/usr/bin/env python3
"""Small app updates: a patch from an old APK to the new one, so phones download only the changes.

    make_patch.py OLD.apk NEW.apk OUT_DIR      → OUT_DIR/patch-<first 16 hex of SHA-256(OLD)>.lqdp
    make_patch.py --check OLD.apk PATCH NEW.apk → rebuilds NEW from OLD + PATCH and compares (exit 1 if different)

Format LQDP1 (read by core/SelfUpdate.kt): b"LQDP1\\0\\0\\0" · new size · ctrl len · diff len (int64 little-endian)
· SHA-256(old) · SHA-256(new) · zlib(ctrl) · zlib(diff) · zlib(extra). ctrl/diff/extra are bsdiff's blocks
(bsdiff4.core.diff), compressed with zlib instead of bzip2 because Android has zlib built in.
"""
import hashlib, os, struct, sys, zlib


def make(old_path, new_path, out_dir):
    import bsdiff4.core as core
    old = open(old_path, "rb").read(); new = open(new_path, "rb").read()
    ctrl, diff, extra = core.diff(old, new)
    c, d, e = (zlib.compress(x, 9) for x in (ctrl, diff, extra))
    old_sha, new_sha = hashlib.sha256(old).digest(), hashlib.sha256(new).digest()
    name = os.path.join(out_dir, f"patch-{old_sha.hex()[:16]}.lqdp")
    with open(name, "wb") as f:
        f.write(b"LQDP1\0\0\0" + struct.pack("<qqq", len(new), len(c), len(d)) + old_sha + new_sha + c + d + e)
    print(f"{name}: {os.path.getsize(name) / 1048576:.1f} MB (full app {len(new) / 1048576:.1f} MB)")
    return name


def apply(old_path, patch_path):
    old = open(old_path, "rb").read(); p = open(patch_path, "rb").read()
    assert p[:5] == b"LQDP1"
    new_size, cl, dl = struct.unpack("<qqq", p[8:32])
    assert p[32:64] == hashlib.sha256(old).digest(), "patch is for another version"
    h = 96
    ctrl = zlib.decompress(p[h:h + cl]); diff = zlib.decompress(p[h + cl:h + cl + dl]); extra = zlib.decompress(p[h + cl + dl:])

    import bsdiff4.core as core
    out = core.patch(old, ctrl, diff, extra)
    assert len(out) == new_size
    assert hashlib.sha256(out).digest() == p[64:96], "rebuilt app doesn't match"
    return bytes(out)


if __name__ == "__main__":
    if sys.argv[1] == "--check":
        ok = apply(sys.argv[2], sys.argv[3]) == open(sys.argv[4], "rb").read()
        print("patch OK" if ok else "patch MISMATCH"); sys.exit(0 if ok else 1)
    make(*sys.argv[1:4])
