# Revo Maven Central releases

The Maven Central group is `io.github.andreafrederica`. The default
`neofontrender` JAR is the Full distribution. The `core` classifier selects
Core. `neofontrender-resources` is the independent font resource pack, and
`neofontrender-ui-enhancements-extras` is the optional RevoUI add-on.

```groovy
repositories { mavenCentral() }

dependencies {
    modImplementation 'io.github.andreafrederica:neofontrender-ui-enhancements:0.8.10'
}
```

Use a mod dependency configuration that remaps the release JARs for your
workspace. RevoUI resolves RevoFont and the ModularUI fork transitively.

## Publishing

The [Maven Central workflow](../../.github/workflows/maven-central.yml)
packages binaries from existing GitHub Releases. The script verifies each
binary against its GitHub SHA-256 digest and uses the tagged source tree for
the sources JAR. The Javadoc classifier contains a documentation link to
that source revision. ModularUI uses the submodule revision shared by the
selected RevoFont and RevoUI release tags and publishes its remapped runtime JAR.

Set the Actions repository variable `CENTRAL_SIGNING_FINGERPRINT` and secret
`CENTRAL_SIGNING_KEY` with the ASCII-armored release signing key. Publish the
corresponding public key to a Central-supported keyserver. Run **Package Maven
Central release** with the three GitHub Release tags. For subsequent releases,
set **artifacts** to the space-separated artifact IDs with new versions.

For local publishing, copy `.env.example` to `.env` and fill in the local GPG
secret-key path and Central Portal token. `.env` is ignored by Git. Run
`powershell -File tools/maven/publish-local.ps1` to package locally. Add
`-Upload` to submit the resulting bundle to Central Portal for validation.
The local script imports the key into `tools/maven/local-gnupg`, which is also
ignored by Git.

Download the signed bundle and upload it in Central Portal. To have Actions
submit it for validation, add the `CENTRAL_TOKEN_USERNAME` and
`CENTRAL_TOKEN_PASSWORD` secrets and select **upload**. Final publication is
available in Central Portal after validation.

For local packaging with a GPG key already available and GitHub CLI authenticated,
download the assets into the three directories and run the same script:

```sh
gh release download 0.8.1 --dir build/central-inputs/main
gh release download uie/0.8.10 --dir build/central-inputs/uie
gh release download typst/0.1.0 --dir build/central-inputs/typst
python3 tools/maven/central_bundle.py \
  --font-tag 0.8.1 --ui-tag uie/0.8.10 --typst-tag typst/0.1.0 \
  --assets build/central-inputs --output build/maven-central.zip \
  --signing-key YOUR_GPG_FINGERPRINT
```
