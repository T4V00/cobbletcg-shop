"""Gives every modified tracked file the line endings it has in HEAD (keeps diffs small)."""
import subprocess, pathlib
root = pathlib.Path(__file__).resolve().parent.parent
top = pathlib.Path(subprocess.check_output(["git", "rev-parse", "--show-toplevel"], cwd=root, text=True).strip())
for f in subprocess.check_output(["git", "diff", "--name-only", "HEAD"], cwd=root, text=True).split("\n"):
    p = top / f
    if not f or not p.exists() or p.suffix not in (".java", ".json", ".py", ".md", ".properties", ".toml"): continue
    old = subprocess.run(["git", "show", "HEAD:" + f], cwd=top, capture_output=True).stdout  # empty for a new file
    b = p.read_bytes(); n = b.replace(b"\r\n", b"\n")
    if old.count(b"\r\n") * 2 > old.count(b"\n"): n = n.replace(b"\n", b"\r\n")
    if n != b: p.write_bytes(n); print("eol", f)
