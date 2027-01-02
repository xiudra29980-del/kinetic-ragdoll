#!/usr/bin/env python3
"""
One-command local build, verification, and multi-version Minecraft Launcher deployment
for the unified Stonecutter Kinetic Ragdoll workspace.

Usage:
  python3 scripts/verify_and_deploy_all.py             # Build all 6 targets, verify, and deploy locally
  python3 scripts/verify_and_deploy_all.py --skip-build # Verify existing build/libs/ jars and deploy locally
  python3 scripts/verify_and_deploy_all.py --no-deploy  # Build and verify only (do not touch Minecraft dir)
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from dataclasses import dataclass
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
MC_ROOT = Path.home() / "Library/Application Support/minecraft"
GRADLE_CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"
SHARED_SYMLINK_DIRS = ("saves", "resourcepacks", "screenshots", "shaderpacks")


@dataclass(frozen=True)
class TargetSpec:
    stonecutter_id: str
    mc_version: str
    loader: str
    install_dir_name: str
    is_modern: bool
    expected_refmap_mixins: int = 0

    def jar_name(self, mod_version: str) -> str:
        suffix = "" if self.loader == "fabric" else f"-{self.loader}"
        return f"kinetic-ragdoll-{mod_version}+{self.mc_version}{suffix}.jar"

    def playground_save_name(self) -> str:
        return f"Kinetic_Ragdoll_Playground_{self.mc_version.replace('.', '_')}"


TARGETS = (
    TargetSpec("1.20.1-fabric", "1.20.1", "fabric", "fabric-loader-1.20.1", is_modern=False),
    TargetSpec("1.20.1-forge", "1.20.1", "forge", "forge-1.20.1", is_modern=False, expected_refmap_mixins=17),
    TargetSpec("1.21.1-fabric", "1.21.1", "fabric", "fabric-loader-1.21.1", is_modern=False),
    TargetSpec("1.21.1-neoforge", "1.21.1", "neoforge", "neoforge-1.21.1", is_modern=False),
    TargetSpec("1.21.11-fabric", "1.21.11", "fabric", "fabric-loader-1.21.11", is_modern=True),
    TargetSpec("1.21.11-neoforge", "1.21.11", "neoforge", "neoforge-1.21.11", is_modern=True),
)


def parse_properties(path: Path) -> dict[str, str]:
    props: dict[str, str] = {}
    if not path.exists():
        return props
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, val = line.split("=", 1)
        props[key.strip()] = val.strip()
    return props


def find_cached_jar(group_path: str, artifact: str, version: str) -> Path | None:
    base = GRADLE_CACHE / group_path / artifact / version
    if not base.exists():
        return None
    exact = f"{artifact}-{version}.jar"
    for p in base.rglob(exact):
        return p
    for p in base.rglob("*.jar"):
        name = p.name
        if not name.endswith(("-sources.jar", "-dev.jar", "-javadoc.jar")):
            return p
    return None


def verify_target(spec: TargetSpec, mod_version: str, check_junit: bool = True) -> tuple[bool, str]:
    jar_path = REPO_ROOT / "build/libs" / spec.jar_name(mod_version)
    if not jar_path.exists():
        return False, f"missing jar: {jar_path}"

    issues: list[str] = []

    # 1. Verify JUnit results if enabled
    tests, fails = 0, 0
    if check_junit:
        xml_dir = REPO_ROOT / "versions" / spec.stonecutter_id / "build/test-results/test"
        if xml_dir.exists():
            for xf in xml_dir.glob("*.xml"):
                root = ET.parse(xf).getroot()
                tests += int(root.attrib.get("tests", 0))
                fails += int(root.attrib.get("failures", 0)) + int(root.attrib.get("errors", 0))
        if tests < 32 or fails > 0:
            issues.append(f"JUnit {tests - fails}/{tests}")

    # 2. Verify JAR metadata and absence of cross-loader / cross-version leakage
    with zipfile.ZipFile(jar_path, "r") as zf:
        names = set(zf.namelist())
        if "kinetic_ragdoll.client.mixins.json" not in names:
            issues.append("missing kinetic_ragdoll.client.mixins.json")
        if "mixins-legacy.json" in names or "mixins-modern.json" in names:
            issues.append("leaked template mixins json")

        if spec.loader == "fabric":
            if "fabric.mod.json" not in names:
                issues.append("missing fabric.mod.json")
            for forbidden in ("META-INF/mods.toml", "META-INF/neoforge.mods.toml", "pack.mcmeta"):
                if forbidden in names:
                    issues.append(f"leaked {forbidden}")
        elif spec.loader == "forge":
            if "META-INF/mods.toml" not in names:
                issues.append("missing META-INF/mods.toml")
            if "pack.mcmeta" not in names:
                issues.append("missing pack.mcmeta")
            if "kinetic_ragdoll.refmap.json" not in names:
                issues.append("missing kinetic_ragdoll.refmap.json")
            else:
                refmap = json.loads(zf.read("kinetic_ragdoll.refmap.json").decode("utf-8"))
                count = len(refmap.get("mappings", {}))
                if spec.expected_refmap_mixins and count != spec.expected_refmap_mixins:
                    issues.append(f"refmap mappings={count} (expected {spec.expected_refmap_mixins})")
            manifest = zf.read("META-INF/MANIFEST.MF").decode("utf-8", errors="replace")
            if "MixinConfigs: kinetic_ragdoll.client.mixins.json" not in manifest:
                issues.append("missing MixinConfigs in MANIFEST.MF")
            for forbidden in ("fabric.mod.json", "META-INF/neoforge.mods.toml"):
                if forbidden in names:
                    issues.append(f"leaked {forbidden}")
        elif spec.loader == "neoforge":
            if "META-INF/neoforge.mods.toml" not in names:
                issues.append("missing META-INF/neoforge.mods.toml")
            for forbidden in ("fabric.mod.json", "META-INF/mods.toml", "pack.mcmeta"):
                if forbidden in names:
                    issues.append(f"leaked {forbidden}")

        if spec.is_modern:
            if any("ModelRigHelper" in n or "RagdollRenderContext" in n for n in names):
                issues.append("leaked legacy rendering classes")
        else:
            if any("LivingEntityRenderStateDuck" in n or "ModelFeatureRendererMixin" in n for n in names):
                issues.append("leaked modern rendering classes")

    size_kb = jar_path.stat().st_size / 1024.0
    if issues:
        return False, f"{size_kb:6.1f} KB | FAIL: {', '.join(issues)}"
    junit_label = f"JUnit {tests}/{tests}" if check_junit else "JUnit skipped"
    return True, f"{size_kb:6.1f} KB | {junit_label} | JAR metadata OK"


def deploy_target(spec: TargetSpec, mod_version: str) -> list[str]:
    notes: list[str] = []
    install_dir = MC_ROOT / "installations" / spec.install_dir_name
    mods_dir = install_dir / "mods"
    mods_dir.mkdir(parents=True, exist_ok=True)

    # 1. Replace old kinetic-ragdoll-*.jar with freshly built jar
    src_jar = REPO_ROOT / "build/libs" / spec.jar_name(mod_version)
    for old in mods_dir.glob("kinetic-ragdoll-*.jar"):
        old.unlink()
    dst_jar = mods_dir / src_jar.name
    shutil.copy2(src_jar, dst_jar)

    # 2. Ensure matching Fabric API & Mod Menu exist for Fabric installations
    if spec.loader == "fabric":
        vprops = parse_properties(REPO_ROOT / "versions" / spec.stonecutter_id / "gradle.properties")
        fapi_ver = vprops.get("fabric_api_version")
        if fapi_ver and not list(mods_dir.glob("fabric-api-*.jar")):
            cached = find_cached_jar("net.fabricmc.fabric-api", "fabric-api", fapi_ver)
            if cached:
                shutil.copy2(cached, mods_dir / cached.name)
                notes.append(f"+{cached.name}")
        mm_ver = vprops.get("modmenu_version")
        if mm_ver and not list(mods_dir.glob("modmenu-*.jar")):
            cached = find_cached_jar("maven.modrinth", "modmenu", mm_ver)
            if cached:
                shutil.copy2(cached, mods_dir / cached.name)
                notes.append(f"+{cached.name}")

    # 3. Ensure standard shared symlinks exist
    for shared in SHARED_SYMLINK_DIRS:
        link_path = install_dir / shared
        target_path = MC_ROOT / shared
        if not link_path.exists() and not link_path.is_symlink() and target_path.exists():
            os.symlink(target_path, link_path)
            notes.append(f"symlink:{shared}")

    # 4. Check matching playground save exists
    save_dir = MC_ROOT / "saves" / spec.playground_save_name()
    if not save_dir.exists():
        notes.append(f"WARN: missing playground save {save_dir.name}")

    return notes


def check_launcher_profiles() -> list[str]:
    profiles_path = MC_ROOT / "launcher_profiles.json"
    if not profiles_path.exists():
        return []
    data = json.loads(profiles_path.read_text(encoding="utf-8"))
    profiles = data.get("profiles", {})
    updated: list[str] = []
    for spec in TARGETS:
        profile = profiles.get(spec.install_dir_name)
        if isinstance(profile, dict) and not profile.get("gameDir"):
            profile["gameDir"] = str(MC_ROOT / "installations" / spec.install_dir_name)
            updated.append(spec.install_dir_name)
    if updated:
        profiles_path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return updated


def main() -> int:
    parser = argparse.ArgumentParser(description="Build, verify, and deploy all 6 Kinetic Ragdoll Stonecutter targets.")
    parser.add_argument("--skip-build", action="store_true", help="Skip ./gradlew buildAll and verify existing build/libs/ jars.")
    parser.add_argument("--skip-junit", action="store_true", help="Skip checking local versions/*/build/test-results/ XML reports (e.g. in CI publish job).")
    parser.add_argument("--no-deploy", action="store_true", help="Skip deploying jars into ~/Library/Application Support/minecraft/installations/.")
    args = parser.parse_args()

    root_props = parse_properties(REPO_ROOT / "gradle.properties")
    mod_version = root_props.get("mod_version")
    if not mod_version:
        print("ERROR: mod_version not found in gradle.properties", file=sys.stderr)
        return 1

    print(f"Kinetic Ragdoll unified pipeline (mod_version={mod_version})")

    if not args.skip_build:
        print("\n==> Step 1: Running ./gradlew buildAll --no-daemon ...")
        res = subprocess.run(["./gradlew", "buildAll", "--no-daemon"], cwd=REPO_ROOT)
        if res.returncode != 0:
            print("ERROR: ./gradlew buildAll failed.", file=sys.stderr)
            return res.returncode

    print("\n==> Step 2: Verifying all 6 target JARs & JUnit results ...")
    all_ok = True
    for spec in TARGETS:
        ok, msg = verify_target(spec, mod_version, check_junit=not args.skip_junit)
        status = "PASS" if ok else "FAIL"
        print(f"  [{status}] {spec.stonecutter_id:16s} -> {spec.jar_name(mod_version):44s} | {msg}")
        if not ok:
            all_ok = False

    if not all_ok:
        print("\nVerification failed; aborting deployment.", file=sys.stderr)
        return 1

    if args.no_deploy:
        print("\nAll 6 targets verified (--no-deploy set).")
        return 0

    if not MC_ROOT.exists():
        print(f"\nMinecraft directory not found at {MC_ROOT}; skipping local deployment.")
        return 0

    print("\n==> Step 3: Deploying all 6 JARs to isolated Minecraft Launcher installations ...")
    for spec in TARGETS:
        notes = deploy_target(spec, mod_version)
        extra = f" ({', '.join(notes)})" if notes else ""
        print(f"  [DEPLOYED] {spec.install_dir_name:22s} <- {spec.jar_name(mod_version)}{extra}")

    updated_profiles = check_launcher_profiles()
    if updated_profiles:
        print(f"\nUpdated gameDir in launcher_profiles.json for: {', '.join(updated_profiles)}")
        print("NOTE: Restart Minecraft Launcher if it was open while updating launcher_profiles.json.")

    print("\nALL 6 TARGETS VERIFIED & DEPLOYED SUCCESSFULLY.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
