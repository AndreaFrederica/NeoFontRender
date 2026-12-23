# Reuse Tiqian's locked compiler and haxelib setup for Kotlin source generation.
# Its full development shell also builds Swift, Android and browser toolchains.
let
  tiqian = builtins.getFlake (toString ../../addons/ui-enhancements/vendor/tiqian);
  system = builtins.currentSystem;
  pkgs = import tiqian.inputs.nixpkgs { inherit system; };
in
pkgs.mkShellNoCC {
  packages = [
    pkgs.haxe
    pkgs.nodejs_22
    pkgs.git
    tiqian.inputs.boring.packages.${system}.driver
  ];
  BORING_SOURCE = toString tiqian.inputs.boring;
  inherit (tiqian.devShells.${system}.default) shellHook;
}
