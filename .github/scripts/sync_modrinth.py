#!/usr/bin/env python3
"""
Syncs one or more GitHub Releases of Kinetic Ragdoll to Modrinth via REST API v2.

Features:
- Downloads the primary playable .jar directly from GitHub Release assets
- Automatically detects loader (fabric / forge / neoforge) from tag suffix and JAR metadata
- Extracts Minecraft version from tag (e.g. v1.6.0+1.20.1-forge -> 1.20.1) or mod metadata
- Copies GitHub Release title, changelog body, and prerelease status -> release/beta/alpha
- Attaches Fabric API (required) + Mod Menu (optional) for Fabric builds, and no extra deps for Forge/NeoForge
- Idempotent: checks existing Modrinth versions first and skips already-published versions
"""

from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path
from typing import Any

USER_AGENT = "xiudra29980-del/kinetic-ragdoll/github-actions-sync"
MODRINTH_API = os.environ.get("MODRINTH_API_BASE", "https://api.modrinth.com/v2").rstrip("/")
GITHUB_API = os.environ.get("GITHUB_API_BASE", "https://api.github.com").rstrip("/")

FABRIC_API_PROJECT_ID = "P7dR8mSH"
MODMENU_PROJECT_ID = "mOgUt4GM"


def append_summary(markdown: str) -> None:
    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as fh:
            fh.write(markdown + "\n")


def http_json(url: str, headers: dict[str, str]) -> Any:
    req = urllib.request.Request(url, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as err:
        body = err.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"HTTP {err.code} for {url}: {body}") from err


def download_file(url: str, dest: Path, headers: dict[str, str]) -> None:
    req = urllib.request.Request(url, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=120) as resp, open(dest, "wb") as out:
            while True:
                chunk = resp.read(65536)
                if not chunk:
                    break
                out.write(chunk)
    except urllib.error.HTTPError as err:
        body = err.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"Failed downloading {url} (HTTP {err.code}): {body}") from err


def inspect_jar_metadata(jar_path: Path) -> tuple[str | None, str | None]:
    """Returns (loader, mc_version) detected from mod metadata inside the JAR."""
    try:
        with zipfile.ZipFile(jar_path, "r") as zf:
            names = set(zf.namelist())
            if "META-INF/neoforge.mods.toml" in names:
                toml = zf.read("META-INF/neoforge.mods.toml").decode("utf-8", errors="replace")
                m = re.search(r'modId\s*=\s*"minecraft"[\s\S]*?versionRange\s*=\s*"\[(\d+\.\d+(?:\.\d+)?)', toml)
                return "neoforge", (m.group(1) if m else None)
            if "META-INF/mods.toml" in names:
                toml = zf.read("META-INF/mods.toml").decode("utf-8", errors="replace")
                m = re.search(r'modId\s*=\s*"minecraft"[\s\S]*?versionRange\s*=\s*"\[(\d+\.\d+(?:\.\d+)?)', toml)
                return "forge", (m.group(1) if m else None)
            if "fabric.mod.json" in names:
                meta = json.loads(zf.read("fabric.mod.json").decode("utf-8"))
                mc_dep = str(meta.get("depends", {}).get("minecraft", ""))
                m = re.search(r"(\d+\.\d+(?:\.\d+)?)", mc_dep)
                return "fabric", (m.group(1) if m else None)
    except Exception:
        pass
    return None, None


def parse_version_metadata(release: dict[str, Any], jar_path: Path, multi_jar_release: bool = False) -> tuple[str, str, str, str]:
    """Returns (version_number, mc_version, loader, version_type)."""
    tag = str(release["tag_name"]).strip()
    tag_version = tag[1:] if tag.startswith("v") else tag
    jar_loader, jar_mc = inspect_jar_metadata(jar_path)

    # For unified multi-jar releases (e.g. tag `v1.7.0` with all 6 jars attached),
    # derive exact Modrinth version_number from the jar filename `kinetic-ragdoll-<version>.jar`.
    jar_stem = jar_path.stem
    jar_version: str | None = None
    m_jar = re.match(r"^kinetic-ragdoll-(.+)$", jar_stem)
    if m_jar:
        jar_version = m_jar.group(1).strip()

    if multi_jar_release and jar_version:
        version_number = jar_version
    elif "+" not in tag_version and jar_version and "+" in jar_version:
        version_number = jar_version
    else:
        version_number = tag_version

    lower_ref = version_number.lower()
    if jar_loader:
        loader = jar_loader
    elif lower_ref.endswith("-neoforge") or "+neoforge" in lower_ref:
        loader = "neoforge"
    elif lower_ref.endswith("-forge") or "+forge" in lower_ref:
        loader = "forge"
    else:
        loader = "fabric"

    mc_version: str | None = None
    if "+" in version_number:
        suffix = version_number.split("+", 1)[1].strip()
        # Strip trailing loader suffix such as -forge / -neoforge / -fabric
        suffix = re.sub(r"-(?:neoforge|forge|fabric)$", "", suffix, flags=re.IGNORECASE)
        if re.fullmatch(r"\d+\.\d+(?:\.\d+)?(?:-[a-zA-Z0-9._-]+)?", suffix):
            mc_version = suffix
    if not mc_version:
        mc_version = jar_mc
    if not mc_version:
        raise RuntimeError(f"Could not determine Minecraft game version from tag '{tag}' or jar '{jar_path.name}'")

    lower_tag = tag.lower()
    if "alpha" in lower_tag:
        version_type = "alpha"
    elif release.get("prerelease") or "beta" in lower_tag or "rc" in lower_tag:
        version_type = "beta"
    else:
        version_type = "release"

    return version_number, mc_version, loader, version_type


def select_playable_jar_assets(release: dict[str, Any]) -> list[dict[str, Any]]:
    assets = release.get("assets") or []
    candidates = [
        a for a in assets
        if str(a.get("name", "")).endswith(".jar")
        and not str(a.get("name", "")).endswith(("-sources.jar", "-dev.jar", "-javadoc.jar", "-slim.jar"))
    ]
    if not candidates:
        names = [a.get("name") for a in assets]
        raise RuntimeError(
            f"No primary playable .jar asset found on GitHub Release '{release.get('tag_name')}'. "
            f"Found assets: {names}"
        )
    candidates.sort(key=lambda a: str(a.get("name", "")))
    return candidates


def fetch_existing_modrinth_versions(project_id: str, token: str) -> set[str]:
    url = f"{MODRINTH_API}/project/{urllib.parse.quote(project_id, safe='')}/version"
    headers = {
        "Authorization": token,
        "User-Agent": USER_AGENT,
        "Accept": "application/json",
    }
    try:
        versions = http_json(url, headers)
        return {str(v.get("version_number", "")) for v in versions if isinstance(v, dict)}
    except RuntimeError as err:
        print(f"::warning::Could not list existing Modrinth versions ({err}); proceeding with upload check.")
        return set()


def sync_single_tag(
    repo: str,
    tag: str,
    project_id: str,
    gh_token: str,
    mr_token: str,
    existing_versions: set[str],
    dry_run: bool,
) -> str:
    gh_headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": USER_AGENT,
        "X-GitHub-Api-Version": "2022-11-28",
    }
    if gh_token:
        gh_headers["Authorization"] = f"Bearer {gh_token}"

    encoded_tag = urllib.parse.quote(tag, safe="")
    release_url = f"{GITHUB_API}/repos/{repo}/releases/tags/{encoded_tag}"
    release: dict[str, Any] = {}
    assets: list[dict[str, Any]] = []
    max_attempts = int(os.environ.get("ASSET_POLL_ATTEMPTS", "15"))
    poll_interval = float(os.environ.get("ASSET_POLL_INTERVAL_SECONDS", "3"))
    for attempt in range(1, max_attempts + 1):
        release = http_json(release_url, gh_headers)
        if release.get("draft"):
            msg = f"Skipped draft release `{tag}`."
            print(msg)
            return msg
        try:
            assets = select_playable_jar_assets(release)
            break
        except RuntimeError:
            if attempt >= max_attempts:
                raise
            print(f"Waiting for .jar asset upload on release {tag} (attempt {attempt}/{max_attempts})...")
            time.sleep(poll_interval)

    multi_jar = len(assets) > 1
    results: list[str] = []

    with tempfile.TemporaryDirectory(prefix="modrinth-sync-") as tmp:
        tmp_dir = Path(tmp)
        for asset in assets:
            jar_name = str(asset["name"])
            download_url = str(asset["browser_download_url"])
            jar_path = tmp_dir / jar_name
            print(f"Downloading {jar_name} from GitHub Release {tag}...")
            download_file(download_url, jar_path, {"User-Agent": USER_AGENT, "Accept": "application/octet-stream"})

            version_number, mc_version, loader, version_type = parse_version_metadata(release, jar_path, multi_jar_release=multi_jar)
            if version_number in existing_versions:
                msg = f"Skipped `{version_number}` (MC `{mc_version}`, `{loader}`): already exists on Modrinth."
                print(msg)
                results.append(msg)
                continue

            if multi_jar:
                loader_title = {"fabric": "Fabric", "forge": "Forge", "neoforge": "NeoForge"}.get(loader, loader)
                release_title = f"Kinetic Ragdoll {version_number} ({loader_title} {mc_version})"
            else:
                release_title = str(release.get("name") or f"Kinetic Ragdoll {version_number}").strip()
            changelog = str(release.get("body") or f"Released {tag} from GitHub.").strip()

            dependencies: list[dict[str, str]] = []
            if loader == "fabric":
                dependencies = [
                    {"project_id": FABRIC_API_PROJECT_ID, "dependency_type": "required"},
                    {"project_id": MODMENU_PROJECT_ID, "dependency_type": "optional"},
                ]

            payload = {
                "name": release_title,
                "version_number": version_number,
                "changelog": changelog,
                "dependencies": dependencies,
                "game_versions": [mc_version],
                "version_type": version_type,
                "loaders": [loader],
                "featured": version_type == "release",
                "status": "listed",
                "project_id": project_id,
                "file_parts": ["file"],
                "primary_file": "file",
            }

            data_path = tmp_dir / f"data-{version_number}.json"
            data_path.write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")

            if dry_run:
                print(f"[DRY-RUN] Would upload {jar_name} to {MODRINTH_API}/version with metadata:")
                print(json.dumps(payload, indent=2, ensure_ascii=False))
                results.append(f"Dry-run OK for `{version_number}` (MC `{mc_version}`, `{loader}`, `{version_type}`, `{jar_name}`).")
                continue

            cmd = [
                "curl",
                "-sS",
                "--fail-with-body",
                "-X",
                "POST",
                f"{MODRINTH_API}/version",
                "-H",
                f"Authorization: {mr_token}",
                "-H",
                f"User-Agent: {USER_AGENT}",
                "-F",
                f"data=<{data_path}",
                "-F",
                f"file=@{jar_path};type=application/java-archive",
            ]
            res = subprocess.run(cmd, capture_output=True, text=True)
            if res.returncode != 0:
                raise RuntimeError(
                    f"Modrinth upload failed for {version_number} (exit {res.returncode}):\n"
                    f"stdout: {res.stdout}\nstderr: {res.stderr}"
                )

            created = json.loads(res.stdout)
            ver_id = created.get("id", "unknown")
            existing_versions.add(version_number)
            ver_url = f"https://modrinth.com/mod/{project_id}/version/{ver_id}"
            msg = f"Published `{version_number}` (MC `{mc_version}`, `{loader}`, `{version_type}`) -> {ver_url}"
            print(msg)
            results.append(msg)

    return "\n  - ".join(results)


def main() -> int:
    repo = os.environ.get("GITHUB_REPOSITORY", "").strip()
    project_id = os.environ.get("MODRINTH_PROJECT_ID", "hr2or9Oj").strip() or "hr2or9Oj"
    gh_token = os.environ.get("GITHUB_TOKEN", "").strip()
    mr_token = os.environ.get("MODRINTH_TOKEN", "").strip()
    raw_tags = os.environ.get("RELEASE_TAGS", "").strip()
    dry_run = os.environ.get("DRY_RUN", "").strip().lower() in ("1", "true", "yes")

    if not repo:
        print("::error::GITHUB_REPOSITORY is required.", file=sys.stderr)
        return 1

    tags = [t.strip() for t in raw_tags.split(",") if t.strip()]
    if not tags:
        print("::error::No release tags provided in RELEASE_TAGS.", file=sys.stderr)
        return 1

    if not mr_token and not dry_run:
        notice = (
            "MODRINTH_TOKEN secret is not configured yet. Skipping Modrinth upload for "
            f"{', '.join(tags)}. Add a Modrinth PAT with `VERSION_CREATE` scope to "
            f"Settings -> Secrets and variables -> Actions -> `MODRINTH_TOKEN`, then re-run "
            "the `Sync Release to Modrinth` workflow via Actions -> Run workflow."
        )
        print(f"::notice::{notice}")
        append_summary(f"### Modrinth Sync Skipped (Token Not Set)\n\n{notice}\n")
        return 0

    existing_versions: set[str] = set()
    if not dry_run:
        existing_versions = fetch_existing_modrinth_versions(project_id, mr_token)
        print(f"Found {len(existing_versions)} existing version(s) on Modrinth project `{project_id}`.")

    results: list[str] = []
    for tag in tags:
        results.append(sync_single_tag(repo, tag, project_id, gh_token, mr_token, existing_versions, dry_run))

    append_summary("### Modrinth Auto-Sync Summary\n\n" + "\n".join(f"- {r}" for r in results) + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
