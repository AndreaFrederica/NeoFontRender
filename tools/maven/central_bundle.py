"""Build a signed Central Portal bundle from verified GitHub Release assets."""

import argparse
import hashlib
import io
import json
import re
import subprocess
import tempfile
from dataclasses import dataclass
from pathlib import Path
from shutil import copyfile, which
from xml.etree import ElementTree as XML
from zipfile import ZIP_DEFLATED, ZipFile, is_zipfile


ROOT = Path(__file__).resolve().parents[2]
GROUP = "io.github.andreafrederica"
OWNER = "AndreaFrederica"
REPO = f"{OWNER}/NeoFontRender"
POM_NAMESPACE = "http://maven.apache.org/POM/4.0.0"


@dataclass
class Release:
    tag: str
    binaries: Path
    commit: str
    versions: dict
    assets: dict


@dataclass
class Component:
    artifact: str
    release: Release
    version_key: str
    title: str
    source_dirs: tuple
    dependencies: tuple = ()
    classifiers: tuple = ()
    suffix: str = ""

    @property
    def version(self):
        return self.release.versions[self.version_key]


def run(*args, cwd=ROOT):
    return subprocess.check_output(args, cwd=cwd)


def read_release(tag, binaries):
    commit = run("git", "rev-parse", f"refs/tags/{tag}^{{commit}}").decode().strip()
    version_file = "gradle/versions.properties"
    if not run("git", "ls-tree", commit, "--", version_file):
        version_file = "gradle.properties"
    listing = run("git", "show", f"{commit}:{version_file}").decode()
    versions = dict(re.findall(r"(?m)^([a-z_]+_version)\s*=\s*([\w.+-]+)", listing))
    gh = which("gh") or which("gh.exe")
    metadata = json.loads(run(gh, "release", "view", tag, "-R", REPO, "--json", "assets"))
    assets = {asset["name"]: asset["digest"] for asset in metadata["assets"]}
    return Release(tag, binaries, commit, versions, assets)


def write_pom(target, item, repo, commit):
    project = XML.Element("project", xmlns=POM_NAMESPACE)

    def fields(parent, **values):
        for name, value in values.items():
            XML.SubElement(parent, name).text = value

    url = f"https://github.com/{repo}"
    fields(project, modelVersion="4.0.0", groupId=GROUP, artifactId=item.artifact,
           version=item.version, name=item.title,
           description=f"{item.title} for Minecraft 1.12.2 Cleanroom.", url=url)
    license_node = XML.SubElement(XML.SubElement(project, "licenses"), "license")
    if item.artifact == "modularui":
        fields(license_node, name="LGPL-3.0", url="https://www.gnu.org/licenses/lgpl-3.0.html")
    else:
        fields(license_node, name="MIT", url="https://opensource.org/license/mit/")
    fields(XML.SubElement(XML.SubElement(project, "developers"), "developer"),
           id=OWNER, name=OWNER, url=f"https://github.com/{OWNER}")
    fields(XML.SubElement(project, "scm"), connection=f"scm:git:{url}.git",
           developerConnection=f"scm:git:ssh://git@github.com/{repo}.git",
           url=f"{url}/tree/{commit}", tag=commit)
    if item.dependencies:
        dependencies = XML.SubElement(project, "dependencies")
        for artifact, version in item.dependencies:
            fields(XML.SubElement(dependencies, "dependency"), groupId=GROUP,
                   artifactId=artifact, version=version)
    XML.indent(project)
    XML.ElementTree(project).write(target, encoding="UTF-8", xml_declaration=True)


def write_sources(target, checkout, commit, paths):
    entries = set()
    with ZipFile(target, "w", ZIP_DEFLATED) as jar:
        for path in paths:
            archive = run("git", "archive", "--format=zip", commit, "--", path, cwd=checkout)
            with ZipFile(io.BytesIO(archive)) as source:
                for member in source.namelist():
                    if member.endswith("/"):
                        continue
                    entry = re.sub(r"^(?:.*?/)?src/(main|extras)/(java|kotlin|resources)/", "", member)
                    # Keep secondary source sets and bundled code with their original paths.
                    if path.startswith(("engine/", "addons/ui-enhancements/vendor/")) or entry in entries:
                        entry = member
                    entries.add(entry)
                    jar.writestr(entry, source.read(member))


def write_docs(target, item, repo, commit):
    with ZipFile(target, "w", ZIP_DEFLATED) as jar:
        jar.writestr("README.md",
                     f"# {item.title}\n\n"
                     f"Source and project documentation are available at "
                     f"https://github.com/{repo}/tree/{commit}.\n")


def checksum(path, algorithm):
    digest = hashlib.new(algorithm)
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def checked_binary(release, name):
    binary = release.binaries / name
    digest = checksum(binary, "sha256")
    if release.assets.get(name) != f"sha256:{digest}":
        raise ValueError(f"SHA-256 mismatch for {release.tag} asset {name}")
    if not is_zipfile(binary):
        raise ValueError(f"Invalid JAR for {release.tag} asset {name}")
    return binary


def build_bundle(args):
    main = read_release(args.font_tag, args.assets / "main")
    ui = read_release(args.ui_tag, args.assets / "uie")
    typst = read_release(args.typst_tag, args.assets / "typst")
    font_version = main.versions["mod_version"]
    ui_version = ui.versions["ui_enhancements_version"]
    mui_version = ui.versions["modularui_version"]
    if main.tag != font_version or ui.tag != f"uie/{ui_version}":
        raise ValueError("Release tags must match the versions in the tagged sources")
    if typst.tag != f"typst/{typst.versions['typst_renderer_version']}":
        raise ValueError("Typst release tag does not match the version in the tagged sources")
    if (ui.versions["mod_version"] != font_version
            or main.versions["modularui_version"] != mui_version):
        raise ValueError("The selected RevoFont and RevoUI tags specify different dependency versions")
    mui_path = "external/ModularUI"
    mui_checkout = ROOT / mui_path
    mui_commit = run("git", "rev-parse", f"{ui.commit}:{mui_path}").decode().strip()
    main_mui_commit = run("git", "rev-parse", f"{main.commit}:{mui_path}").decode().strip()
    if mui_commit != main_mui_commit:
        raise ValueError(f"The release tags use different ModularUI commits for {mui_version}")
    mui_properties = run("git", "show", f"{mui_commit}:buildscript.properties",
                         cwd=mui_checkout).decode()
    if not re.search(rf"(?m)^modVersion\s*=\s*{re.escape(mui_version)}\s*$", mui_properties):
        raise ValueError("ModularUI source and version do not match")

    font = ("neofontrender", font_version)
    base = ("neofontrender-ui-enhancements", ui_version)
    mui = ("modularui", mui_version)
    uie_path = "addons/ui-enhancements"
    components = [
        Component(font[0], main, "mod_version", "RevoFont",
                  ("src/main", "engine/text-core/src/main", "LICENSE"),
                  dependencies=(mui,), classifiers=("core",), suffix="-full"),
        Component("neofontrender-resources", main, "mod_version", "RevoFont Resources",
                  ("src/resourcePack", "src/main/java/neofontrender/resources", "LICENSE")),
        Component(base[0], ui, "ui_enhancements_version", "RevoUI",
                  (f"{uie_path}/src/main", "addons/ui-enhancements-text/src/main",
                   "engine/audio/src/main", f"{uie_path}/NOTICE.md", "LICENSE"),
                  dependencies=(font, mui)),
        Component(f"{base[0]}-extras", ui, "ui_enhancements_version", "RevoUI Extras",
                  (f"{uie_path}/src/extras", f"{uie_path}/vendor/salutation-upstream",
                   "engine/audio/src/main", f"{uie_path}/NOTICE.md", "LICENSE"),
                  dependencies=(base,)),
    ]
    addons = (
        (ui, "ui-enhancements-controller", "RevoUI Controller", (base,)),
        (ui, "ui-enhancements-server", "RevoUI Server", ()),
        (ui, "electric-elytra", "Electric Elytra", (base,)),
        (ui, "mui-xml-showcase", "ModularUI XML Showcase", (mui,)),
        (typst, "inline-content-showcase", "Inline Content Showcase", (base,)),
        (typst, "typst-renderer", "Revo Typst Renderer", (font,)),
    )
    for release, addon, title, deps in addons:
        paths = (f"addons/{addon}/src/main", "LICENSE")
        if addon == "typst-renderer":
            paths += ("engine/typst-render/src/main", "engine/typst-render/native/src",
                      "addons/typst-renderer/NOTICE.md")
        components.append(Component(f"neofontrender-{addon}", release,
                                    f"{addon.replace('-', '_')}_version", title, paths, deps))
    components.append(Component(mui[0], ui, "modularui_version", "ModularUI Revo Fork",
                                ("src/main", "LICENSE")))
    if args.only:
        unknown = set(args.only) - {item.artifact for item in components}
        if unknown:
            raise ValueError(f"Unknown artifact IDs: {', '.join(sorted(unknown))}")
        components = [item for item in components if item.artifact in args.only]

    args.output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=args.output.parent) as temp:
        staging = Path(temp)
        for item in components:
            repo, checkout, commit = REPO, ROOT, item.release.commit
            if item.artifact == "modularui":
                repo, checkout, commit = f"{OWNER}/ModularUI", mui_checkout, mui_commit
            basename = f"{item.artifact}-{item.version}"
            dest = staging / GROUP.replace(".", "/") / item.artifact / item.version
            dest.mkdir(parents=True)
            copyfile(checked_binary(item.release, f"{basename}{item.suffix}.jar"),
                     dest / f"{basename}.jar")
            for classifier in item.classifiers:
                name = f"{basename}-{classifier}.jar"
                copyfile(checked_binary(item.release, name), dest / name)
            write_pom(dest / f"{basename}.pom", item, repo, commit)
            write_sources(dest / f"{basename}-sources.jar", checkout, commit, item.source_dirs)
            write_docs(dest / f"{basename}-javadoc.jar", item, repo, commit)
            for artifact in sorted(dest.iterdir()):
                subprocess.run(["gpg", "--batch", "--local-user", args.signing_key,
                                "--armor", "--detach-sign", str(artifact)], check=True)
                for algorithm in ("md5", "sha1", "sha256", "sha512"):
                    artifact.with_suffix(f"{artifact.suffix}.{algorithm}").write_text(
                        checksum(artifact, algorithm), encoding="ascii")
            print(f"Signed {GROUP}:{item.artifact}:{item.version}", flush=True)
        bundle = staging / "bundle.zip"
        with ZipFile(bundle, "w") as zip_file:
            for artifact in sorted((staging / "io").rglob("*")):
                if artifact.is_file():
                    zip_file.write(artifact, artifact.relative_to(staging))
        bundle.replace(args.output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--font-tag", required=True)
    parser.add_argument("--ui-tag", required=True)
    parser.add_argument("--typst-tag", required=True)
    parser.add_argument("--assets", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--signing-key", required=True, help="GPG signing key fingerprint")
    parser.add_argument("--only", nargs="+", help="Publish only these artifact IDs")
    build_bundle(parser.parse_args())
