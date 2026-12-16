#!/usr/bin/env python3
"""Generate unslopped GitHub Release notes with contributor credits and SHA-256 checksums."""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import pathlib
import re
import subprocess
import sys
import urllib.error
import urllib.request
from collections import Counter, defaultdict
from dataclasses import dataclass

SECTION_ORDER = [
    ("feat", "Features"),
    ("fix", "Fixes"),
    ("improve", "Improvements"),
    ("test", "Tests"),
    ("docs", "Documentation"),
    ("build", "Build and CI"),
]

TYPE_TO_SECTION = {
    "feat": "feat",
    "fix": "fix",
    "perf": "improve",
    "refactor": "improve",
    "style": "improve",
    "test": "test",
    "docs": "docs",
    "ci": "build",
    "build": "build",
    "chore": "build",
    "revert": "fix",
}

PRESERVE_CASE_TOKENS = {
    "DialogAPI",
    "DialogAPI-skript",
    "Skript",
    "Oathbound",
    "Wayfinder",
    "Stonecutter",
    "Gradle",
    "DialogAnimations",
    "Nexo",
    "Paper",
    "Minecraft",
    "Java",
    "Maven",
    "YAML",
    "JSON",
    "PNG",
    "HTTP",
    "GLSL",
    "GitBook",
    "GitHub",
    "SHA-256",
    "SHA-1",
    "CI",
    "CD",
    "PR",
    "API",
    "PixelCanvas",
    "SpriteAtlas",
    "DialogFonts",
    "DialogEngine",
    "HttpPackHost",
    "NexoPackHost",
    "OathboundMenu",
    "README.md",
}

BANNED_PROSE_PATTERNS = [
    r"\badditionally\b",
    r"\bcrucial\b",
    r"\bdelve\b",
    r"\benhance\w*\b",
    r"\bfoster\w*\b",
    r"\blandscape\b",
    r"\bpivotal\b",
    r"\bshowcase\w*\b",
    r"\btestament\b",
    r"\bunderscore\w*\b",
    r"\bvibrant\b",
    r"\bserves as\b",
    r"\bstands as\b",
    r"\bboasts\b",
    r"\butiliz\w*\b",
    r"\bleverag\w*\b",
    r"\bsubstrate\b",
    r"\bwedge\b",
    r"\bvector\b",
    r"\bnexus\b",
    r"\bprimitive\w*\b",
    r"\bharness\w*\b",
    r"\bsurface\b",
    r"\bscaffolding\b",
    r"\bparadigm\w*\b",
    r"\bratchet\b",
    r"\bnorth star\b",
    r"\bflywheel\b",
    r"\bin order to\b",
    r"\bseamless\w*\b",
    r"\brobust\b",
    r"\bcomprehensive\b",
    r"\bstreamlin\w*\b",
    r"\bempower\w*\b",
    r"\bcutting[- ]edge\b",
    r"\bgame[- ]chang\w*\b",
    r"\bdeep dive\b",
    r"\bnot\s+just\b",
    r"\bnot\s+only\b",
    r"\be\.g\.",
    r"\bi\.e\.",
    r"\bvs\.",
    r"\bw/",
]

NOREPLY_RE = re.compile(r"^(?:\d+\+)?([A-Za-z0-9-]+)@users\.noreply\.github\.com$", re.IGNORECASE)
COAUTHOR_RE = re.compile(r"^Co-authored-by:\s*(.+?)\s*<([^>]+)>\s*$", re.IGNORECASE | re.MULTILINE)
CONVENTIONAL_RE = re.compile(r"^([a-zA-Z]+)(?:\(([^)]+)\))?(!)?:\s*(.+)$")
MERGE_PR_RE = re.compile(r"^Merge pull request #(\d+)\b")
SUBJECT_PR_RE = re.compile(r"\(#(\d+)\)\s*$")
SAFE_REPO_RE = re.compile(r"^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
SAFE_TAG_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$")
SAFE_SHA_RE = re.compile(r"^[0-9a-f]{40}(?:[0-9a-f]{24})?$")


@dataclass(frozen=True)
class Contributor:
    key: str
    display: str
    login: str | None


@dataclass(frozen=True)
class CommitInfo:
    sha: str
    short_sha: str
    author_name: str
    author_email: str
    subject: str
    body: str
    pr_number: int | None


@dataclass(frozen=True)
class ArtifactInfo:
    name: str
    size_bytes: int
    sha256: str


def run_git(args: list[str], cwd: pathlib.Path | None = None) -> str:
    proc = subprocess.run(
        ["git", *args],
        cwd=str(cwd) if cwd else None,
        check=True,
        capture_output=True,
        text=True,
    )
    return proc.stdout


def detect_previous_tag(current_tag: str) -> str | None:
    try:
        out = run_git(["tag", "--merged", "HEAD", "--sort=-v:refname", "v*"])
    except subprocess.CalledProcessError:
        return None
    for line in out.splitlines():
        tag = line.strip()
        if not tag or tag == current_tag:
            continue
        if tag.endswith("-dev") or tag.endswith("-nightly"):
            continue
        return tag
    return None


def map_commits_to_prs(rev_range: str) -> dict[str, int]:
    """Map individual commit SHAs to their innermost PR number from merge commits."""
    mapping: dict[str, int] = {}
    try:
        out = run_git(["log", "--reverse", "--merges", "--format=%H%x1f%s%x1f%P", rev_range, "--"])
    except subprocess.CalledProcessError:
        return mapping
    for line in out.splitlines():
        if not line.strip():
            continue
        parts = line.split("\x1f")
        if len(parts) < 3:
            continue
        _merge_sha, subject, parents_raw = parts[0], parts[1], parts[2]
        m = MERGE_PR_RE.match(subject.strip())
        if not m:
            continue
        pr_num = int(m.group(1))
        parents = parents_raw.split()
        if len(parents) < 2:
            continue
        first_parent, second_parent = parents[0], parents[1]
        try:
            branch_commits = run_git(["rev-list", f"{first_parent}..{second_parent}"]).splitlines()
        except subprocess.CalledProcessError:
            continue
        for csha in branch_commits:
            csha = csha.strip()
            if csha and csha not in mapping:
                mapping[csha] = pr_num
    return mapping


def collect_commits(prev_tag: str | None) -> list[CommitInfo]:
    rev_range = f"{prev_tag}..HEAD" if prev_tag else "HEAD"
    pr_map = map_commits_to_prs(rev_range)
    raw = run_git(
        ["log", "--no-merges", "--format=%H%x1f%h%x1f%an%x1f%ae%x1f%s%x1f%b%x1e", rev_range, "--"]
    )
    commits: list[CommitInfo] = []
    for entry in raw.split("\x1e"):
        entry = entry.strip("\n")
        if not entry.strip():
            continue
        parts = entry.split("\x1f")
        if len(parts) < 6:
            continue
        sha, short_sha, author_name, author_email, subject, body = [p.strip() for p in parts[:6]]
        pr_num = pr_map.get(sha)
        if pr_num is None:
            sm = SUBJECT_PR_RE.search(subject)
            if sm:
                pr_num = int(sm.group(1))
        commits.append(
            CommitInfo(
                sha=sha,
                short_sha=short_sha,
                author_name=author_name,
                author_email=author_email,
                subject=subject,
                body=body,
                pr_number=pr_num,
            )
        )
    return commits


def fetch_github_login(repo: str, sha: str, token: str | None) -> str | None:
    if not token or not SAFE_REPO_RE.match(repo) or not SAFE_SHA_RE.match(sha):
        return None
    url = f"https://api.github.com/repos/{repo}/commits/{sha}"
    req = urllib.request.Request(
        url,
        headers={
            "Accept": "application/vnd.github+json",
            "Authorization": f"Bearer {token}",
            "User-Agent": "DialogAPI-Release-Notes/1.0",
            "X-GitHub-Api-Version": "2022-11-28",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            data = json.loads(resp.read().decode("utf-8"))
        author = data.get("author") or {}
        login = author.get("login")
        return str(login) if login else None
    except (urllib.error.URLError, TimeoutError, ValueError, KeyError):
        return None


def resolve_contributor(
    repo: str,
    sha: str | None,
    name: str,
    email: str,
    token: str | None,
    cache: dict[tuple[str, str], Contributor],
) -> Contributor:
    cache_key = (name.strip(), email.strip().lower())
    if cache_key in cache:
        return cache[cache_key]

    login: str | None = None
    m = NOREPLY_RE.match(email.strip())
    if m:
        login = m.group(1)
    elif sha and token:
        login = fetch_github_login(repo, sha, token)

    if login:
        contributor = Contributor(
            key=f"gh:{login.lower()}",
            display=f"[@{login}](https://github.com/{login})",
            login=login,
        )
    else:
        clean_name = sanitize_prose(name.strip()) or "Unknown contributor"
        contributor = Contributor(
            key=f"name:{clean_name.lower()}",
            display=clean_name,
            login=None,
        )
    cache[cache_key] = contributor
    return contributor


def collect_prior_contributor_keys(
    prev_tag: str | None,
    repo: str,
    token: str | None,
    cache: dict[tuple[str, str], Contributor],
) -> set[str]:
    if not prev_tag:
        return set()
    try:
        raw = run_git(["log", prev_tag, "--no-merges", "--format=%H%x1f%an%x1f%ae"])
    except subprocess.CalledProcessError:
        return set()
    keys: set[str] = set()
    for line in raw.splitlines():
        parts = line.split("\x1f")
        if len(parts) < 3:
            continue
        sha, name, email = parts[0].strip(), parts[1].strip(), parts[2].strip()
        c = resolve_contributor(repo, sha, name, email, token, cache)
        keys.add(c.key)
    return keys


def sanitize_prose(text: str) -> str:
    """Apply mechanical unslop normalization to commit subjects and display strings."""
    s = text.strip()
    # Replace curly quotes and dashes
    s = s.replace("\u201c", '"').replace("\u201d", '"')
    s = s.replace("\u2018", "'").replace("\u2019", "'")
    s = s.replace("\u2014", ", ").replace("\u2013", " to ")
    s = s.replace("\u2192", " to ").replace("->", " to ")
    # Replace standalone ampersands and abbreviations
    s = re.sub(r"\s+&\s+", " and ", s)
    s = re.sub(r"-vs-", " versus ", s, flags=re.IGNORECASE)
    s = re.sub(r"\bvs\.\s*", "versus ", s, flags=re.IGNORECASE)
    s = re.sub(r"\bvs\b", "versus", s, flags=re.IGNORECASE)
    s = re.sub(r"\be\.g\.,?\s*", "such as ", s, flags=re.IGNORECASE)
    s = re.sub(r"\bi\.e\.,?\s*", "that is ", s, flags=re.IGNORECASE)
    s = re.sub(r"\bin order to\b", "to", s, flags=re.IGNORECASE)
    s = re.sub(r"\butiliz(e|ed|es|ing)\b", lambda m: {"e": "use", "ed": "used", "es": "uses", "ing": "using"}[m.group(1).lower()], s, flags=re.IGNORECASE)
    s = re.sub(r"\bleverag(e|ed|es|ing)\b", lambda m: {"e": "use", "ed": "used", "es": "uses", "ing": "using"}[m.group(1).lower()], s, flags=re.IGNORECASE)
    # Replace spaced hyphens used as dashes
    s = re.sub(r"\s+-\s+", ", ", s)
    # Remove trailing PR reference already linked separately
    s = SUBJECT_PR_RE.sub("", s).strip()
    # Collapse repeated punctuation or whitespace
    s = re.sub(r",\s*,+", ", ", s)
    s = re.sub(r"\s{2,}", " ", s)
    return s.strip()


def sentence_case_first(text: str) -> str:
    if not text:
        return text
    first_word = text.split(" ", 1)[0]
    if first_word in PRESERVE_CASE_TOKENS or first_word.startswith("`"):
        return text
    return text[0].upper() + text[1:]


def classify_commit(subject: str) -> tuple[str, str, bool]:
    """Return (section_id, clean_description, is_breaking)."""
    raw = subject.strip()
    if raw.startswith("GITBOOK-SITE:"):
        rest = sanitize_prose(raw.removeprefix("GITBOOK-SITE:").strip())
        return ("docs", sentence_case_first(rest or "Sync GitBook site configuration"), False)

    m = CONVENTIONAL_RE.match(raw)
    if m:
        ctype = m.group(1).lower()
        scope = m.group(2).strip() if m.group(2) else ""
        breaking = bool(m.group(3))
        desc = sentence_case_first(sanitize_prose(m.group(4)))
        section = TYPE_TO_SECTION.get(ctype, "build")
        if scope and scope.lower() not in desc.lower():
            first_word = desc.split(" ", 1)[0] if desc else ""
            lowered = desc if first_word in PRESERVE_CASE_TOKENS or first_word.startswith("`") else (desc[0].lower() + desc[1:] if desc else desc)
            desc = f"In `{scope}`, {lowered}"
        return (section, desc, breaking)

    desc = sentence_case_first(sanitize_prose(raw))
    return ("build", desc, False)


def sha256_file(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def format_size(num_bytes: int) -> str:
    if num_bytes < 1024:
        return f"{num_bytes} B"
    if num_bytes < 1024 * 1024:
        return f"{num_bytes / 1024:.1f} KiB"
    return f"{num_bytes / (1024 * 1024):.2f} MiB"


def collect_and_verify_artifacts(dist_dir: pathlib.Path) -> list[ArtifactInfo]:
    if not dist_dir.is_dir():
        raise FileNotFoundError(f"Distribution directory does not exist: {dist_dir}")

    sums_file = dist_dir / "SHA256SUMS.txt"
    expected_sums: dict[str, str] = {}
    if sums_file.is_file():
        for line in sums_file.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line:
                continue
            parts = line.split()
            if len(parts) >= 2:
                expected_sums[parts[1].lstrip("*")] = parts[0].lower()

    artifacts: list[ArtifactInfo] = []
    for path in sorted(dist_dir.iterdir(), key=lambda p: p.name.lower()):
        if not path.is_file():
            continue
        if path.name.endswith(".sha256") or path.name in {"SHA256SUMS.txt", "RELEASE_NOTES.md"}:
            continue
        digest = sha256_file(path)
        if path.name in expected_sums and expected_sums[path.name] != digest:
            raise ValueError(
                f"SHA-256 mismatch for {path.name}: SHA256SUMS.txt has {expected_sums[path.name]}, actual is {digest}"
            )
        sidecar = dist_dir / f"{path.name}.sha256"
        if sidecar.is_file():
            sidecar_digest = sidecar.read_text(encoding="utf-8").strip().split()[0].lower()
            if sidecar_digest != digest:
                raise ValueError(
                    f"SHA-256 mismatch for {path.name}: {sidecar.name} has {sidecar_digest}, actual is {digest}"
                )
        artifacts.append(ArtifactInfo(name=path.name, size_bytes=path.stat().st_size, sha256=digest))

    if not artifacts:
        raise ValueError(f"No downloadable artifacts found in {dist_dir}")
    return artifacts


def build_release_notes(
    repo: str,
    tag: str,
    prev_tag: str | None,
    commits: list[CommitInfo],
    artifacts: list[ArtifactInfo],
    prerelease: bool,
    token: str | None,
) -> str:
    contrib_cache: dict[tuple[str, str], Contributor] = {}
    prior_keys = collect_prior_contributor_keys(prev_tag, repo, token, contrib_cache)

    grouped: dict[str, list[str]] = defaultdict(list)
    breaking_notes: list[str] = []
    contributor_counts: Counter[str] = Counter()
    contributor_by_key: dict[str, Contributor] = {}

    for commit in commits:
        author = resolve_contributor(
            repo, commit.sha, commit.author_name, commit.author_email, token, contrib_cache
        )
        contributor_counts[author.key] += 1
        contributor_by_key[author.key] = author

        # Credit any Co-authored-by trailers without double-counting the primary author
        seen_in_commit = {author.key}
        for co_name, co_email in COAUTHOR_RE.findall(commit.body):
            co = resolve_contributor(repo, None, co_name, co_email, token, contrib_cache)
            if co.key not in seen_in_commit:
                contributor_counts[co.key] += 1
                contributor_by_key[co.key] = co
                seen_in_commit.add(co.key)

        section, desc, breaking = classify_commit(commit.subject)
        if not desc:
            continue
        desc = desc.rstrip(".")

        commit_link = f"[`{commit.short_sha}`](https://github.com/{repo}/commit/{commit.sha})"
        if commit.pr_number is not None:
            pr_link = f"[#{commit.pr_number}](https://github.com/{repo}/pull/{commit.pr_number})"
            ref_part = f"in {commit_link} and {pr_link}"
        else:
            ref_part = f"in {commit_link}"

        bullet = f"- {desc}, by {author.display} {ref_part}."
        grouped[section].append(bullet)
        if breaking or "BREAKING CHANGE" in commit.body:
            breaking_notes.append(bullet)

    lines: list[str] = []
    if prerelease:
        lines.append(
            f"Development build `{tag}` for Paper 1.21.11 through 26.4, built from `main`."
        )
    elif prev_tag:
        lines.append(
            f"Release `{tag}` for Paper 1.21.11 through 26.4, covering changes since `{prev_tag}`."
        )
    else:
        lines.append(
            f"Release `{tag}` for Paper 1.21.11 through 26.4."
        )
    lines.append("")

    # Downloads and SHA-256 table first so server admins find artifacts right away
    lines.append("## Downloads and SHA-256 checksums")
    lines.append("")
    lines.append("| Artifact | Size | SHA-256 |")
    lines.append("| --- | ---: | --- |")
    for art in artifacts:
        dl_url = f"https://github.com/{repo}/releases/download/{tag}/{art.name}"
        lines.append(f"| [{art.name}]({dl_url}) | {format_size(art.size_bytes)} | `{art.sha256}` |")
    lines.append("")
    lines.append(
        "Compare the SHA-256 hash of each downloaded JAR against the table above before copying it to your server `plugins/` folder."
    )
    lines.append("")
    lines.append("```bash")
    lines.append("sha256sum " + " ".join(art.name for art in artifacts))
    lines.append("```")
    lines.append("")
    lines.append("On Windows PowerShell, check a downloaded JAR with `Get-FileHash`:")
    lines.append("")
    lines.append("```powershell")
    lines.append(f"Get-FileHash {artifacts[0].name} -Algorithm SHA256")
    lines.append("```")
    lines.append("")

    # Changes
    lines.append("## Changes")
    lines.append("")
    if breaking_notes:
        lines.append("### Breaking changes")
        lines.append("")
        lines.extend(breaking_notes)
        lines.append("")

    any_change = False
    for sec_id, sec_title in SECTION_ORDER:
        items = grouped.get(sec_id)
        if not items:
            continue
        any_change = True
        lines.append(f"### {sec_title}")
        lines.append("")
        lines.extend(items)
        lines.append("")

    if not any_change:
        lines.append("No new source commits were recorded since the previous release.")
        lines.append("")

    # Contributors
    lines.append("## Contributors")
    lines.append("")
    if contributor_counts:
        ordered = sorted(
            contributor_counts.items(),
            key=lambda kv: (-kv[1], contributor_by_key[kv[0]].display.lower()),
        )
        for key, count in ordered:
            contrib = contributor_by_key[key]
            noun = "commit" if count == 1 else "commits"
            if prev_tag and key not in prior_keys:
                lines.append(f"- {contrib.display}, {count} {noun}, first contribution.")
            else:
                lines.append(f"- {contrib.display}, {count} {noun}.")
    else:
        lines.append("No commits in this release range.")
    lines.append("")

    # Full comparison link
    if prev_tag:
        compare_url = f"https://github.com/{repo}/compare/{prev_tag}...{tag}"
        lines.append(f"Compare full diff from [`{prev_tag}` to `{tag}`]({compare_url}).")
    else:
        commits_url = f"https://github.com/{repo}/commits/{tag}"
        lines.append(f"Browse all commits in [`{tag}`]({commits_url}).")

    return "\n".join(lines).strip() + "\n"


def lint_unslop(markdown: str) -> list[str]:
    """Verify generated release notes follow the repository's unslop prose rules."""
    stripped = re.sub(r"```[\s\S]*?```", lambda m: "\n" * m.group(0).count("\n"), markdown)
    stripped = re.sub(r"`[^`\n]+`", "CODE", stripped)
    stripped = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", stripped)

    errors: list[str] = []
    raw_lines = markdown.splitlines()
    for idx, line in enumerate(stripped.splitlines(), 1):
        for ch, label in [
            ("\u2014", "em-dash"),
            ("\u2013", "en-dash"),
            ("\u201c", "curly-quote"),
            ("\u201d", "curly-quote"),
            ("\u2018", "curly-quote"),
            ("\u2019", "curly-quote"),
            ("\u2192", "unicode-arrow"),
        ]:
            if ch in line:
                errors.append(f"line {idx}: {label}: {raw_lines[idx - 1]}")
        if "->" in line:
            errors.append(f"line {idx}: ascii-arrow: {raw_lines[idx - 1]}")
        if re.search(r"\*\*[^*]+:\*\*|\*\*[^*]+\*\*:", line):
            errors.append(f"line {idx}: bold-label-colon: {raw_lines[idx - 1]}")
        if re.search(r"[\U0001F300-\U0001FAFF\u2600-\u27BF]", line):
            errors.append(f"line {idx}: emoji: {raw_lines[idx - 1]}")
        if not line.strip().startswith("#"):
            for pat in BANNED_PROSE_PATTERNS:
                if re.search(pat, line, re.IGNORECASE):
                    errors.append(f"line {idx}: banned({pat}): {raw_lines[idx - 1]}")
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", required=True, help="GitHub repository in owner/name format")
    parser.add_argument("--tag", required=True, help="Release tag, for example v1.0.0")
    parser.add_argument("--prev-tag", default="", help="Previous release tag; auto-detected if empty")
    parser.add_argument("--dist-dir", required=True, help="Directory with release artifacts; SHA256SUMS.txt is verified when present")
    parser.add_argument("--output", required=True, help="Output Markdown path")
    parser.add_argument("--prerelease", action="store_true", help="Mark notes as a development prerelease")
    parser.add_argument("--no-api", action="store_true", help="Skip GitHub API lookups for commit authors")
    parser.add_argument("--lint", action="store_true", help="Fail if generated notes violate unslop rules")
    args = parser.parse_args()

    if not SAFE_REPO_RE.match(args.repo):
        raise ValueError(f"Invalid repository format: {args.repo}")
    if not SAFE_TAG_RE.match(args.tag):
        raise ValueError(f"Invalid tag format: {args.tag}")
    if args.prev_tag.strip() and not SAFE_TAG_RE.match(args.prev_tag.strip()):
        raise ValueError(f"Invalid previous tag format: {args.prev_tag}")

    token = None if args.no_api else os.environ.get("GITHUB_TOKEN")
    prev_tag = args.prev_tag.strip() or detect_previous_tag(args.tag)
    commits = collect_commits(prev_tag)
    artifacts = collect_and_verify_artifacts(pathlib.Path(args.dist_dir))
    notes = build_release_notes(
        repo=args.repo,
        tag=args.tag,
        prev_tag=prev_tag,
        commits=commits,
        artifacts=artifacts,
        prerelease=args.prerelease,
        token=token,
    )

    out_path = pathlib.Path(args.output)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(notes, encoding="utf-8")

    if args.lint:
        errors = lint_unslop(notes)
        if errors:
            sys.stderr.write("Unslop lint failed on generated release notes:\n")
            for err in errors:
                sys.stderr.write(f"  - {err}\n")
            return 1
        print(f"Generated {out_path} ({len(artifacts)} artifacts, {len(commits)} commits) and passed unslop lint.")
    else:
        print(f"Generated {out_path} ({len(artifacts)} artifacts, {len(commits)} commits).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
