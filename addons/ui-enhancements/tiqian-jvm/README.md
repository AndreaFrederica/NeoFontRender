# Tiqian JVM integration

This project compiles the `kotlin-f32` bundle from the pinned `../vendor/tiqian`
submodule. Tiqian now maintains its engine in Haxe. The upstream Boring driver
reads `boring.json` and generates Kotlin; the former handwritten Kotlin source
directories are no longer build inputs. Generated files remain ignored.

Build with Java 25 from the NeoFontRender root:

```powershell
.\gradlew.bat :addons:ui-enhancements:tiqian-jvm:jvmJar
.\gradlew.bat :addons:ui-enhancements:tiqian-jvm:generatedTestSuite
```

On Windows, generation requires Python 3.9 or newer and Node.js on `PATH`.
`tools/tiqian/generate-windows.py` downloads official, immutable tool archives,
verifies their SHA-256 checksums, and caches them under `.gradle/tiqian-tools`.
The compiler and Reflaxe revisions must match Tiqian's `flake.lock`.
The script compiles the upstream driver, then invokes its `gen kotlin-f32`
command. It does not compile the engine through a separate HXML entry point.

The pinned Boring compiler's `computeRelativePath` splits only on `/`, while
the Windows driver supplies native paths containing `\`. Its test output then
tries to create an invalid `F:` directory below the bundle output. The bootstrap
normalizes the two path inputs in its ignored compiler copy. This guarded patch
changes path handling only; the Tiqian source stays unchanged.

On Linux and macOS, the default command is `nix develop -c boring gen kotlin-f32
--project boring.json` inside the submodule. A prepared driver can be supplied
with `-Ptiqian_boring_executable=<path>`. That driver must use the compiler view
under `.haxelib/boring/git` with `.boring-flake-revision` matching `flake.lock`.

The JVM jar embeds both licenses and `META-INF/tiqian-generation.properties`,
recording the source revision, compiler revision, bundle, and Windows patch.
Its version includes the source revision to distinguish it from older embedded
engines. `generatedTestSuite` runs the upstream generated tests with their
resources and records JSONL results under this project's build directory.
