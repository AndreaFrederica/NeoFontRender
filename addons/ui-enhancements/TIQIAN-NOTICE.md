# Tiqian

Revo UI contains JVM binaries built from Tiqian, licensed under the Mozilla Public License 2.0.

- Upstream: https://github.com/tiqian-cjk/tiqian
- Source revision: `bb2c6974a84f2f21340721edef0ff54ec2394bf9`
- Corresponding source: the `vendor/tiqian` Git submodule in this repository

The generated JVM runtime also includes Boring code under the MIT license
(`META-INF/LICENSE-Boring.txt` in the embedded Tiqian jar). Generation uses
compiler revision `bb39d055f39c28aa02ccee730134f9afe67475bc`. The Windows
build applies the documented compiler path separator patch; see `tiqian-jvm/README.md`.

NeoFontRender's integration and host adapters are separate files under NeoFontRender's license.
