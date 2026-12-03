{
  description = "Gum development environment";

  inputs = {
    nixpkgs.url = "https://channels.nixos.org/nixpkgs-unstable/nixexprs.tar.xz";

    flake-compat = {
      url = "github:edolstra/flake-compat";
      flake = false;
    };

    treefmt-nix = {
      url = "github:numtide/treefmt-nix";
      inputs.nixpkgs.follows = "nixpkgs";
    };

    git-hooks-nix = {
      url = "github:cachix/git-hooks.nix";
      inputs.nixpkgs.follows = "nixpkgs";
      inputs.flake-compat.follows = "flake-compat";
    };
  };

  outputs = {
    nixpkgs,
    treefmt-nix,
    git-hooks-nix,
    ...
  }: let
    inherit (nixpkgs) lib;

    platforms = ["aarch64-darwin" "x86_64-linux"];
    forAllPlatforms = f:
      lib.genAttrs platforms (system:
        f (import nixpkgs {
          inherit system;
          # The Android SDK is unfree and asks for its license to be accepted.
          config = {
            allowUnfree = true;
            android_sdk.accept_license = true;
          };
        }));

    platform = pkgs: rec {
      androidSdk = pkgs.callPackage ./nix/androidSdk.nix {};
      treefmt = (treefmt-nix.lib.evalModule pkgs ./nix/treefmt.nix).config.build.wrapper;
      gitHooks = pkgs.callPackage ./nix/gitHooks.nix {
        inherit treefmt;
        run = git-hooks-nix.lib.${pkgs.stdenv.hostPlatform.system}.run;
      };
      devShell = pkgs.callPackage ./nix/devShell.nix {inherit androidSdk gitHooks treefmt;};
    };
  in {
    devShells = forAllPlatforms (pkgs: {
      default = (platform pkgs).devShell;
    });

    # `nix fmt` formats Kotlin with ktfmt and Nix with alejandra.
    formatter = forAllPlatforms (pkgs: (platform pkgs).treefmt);
  };
}
