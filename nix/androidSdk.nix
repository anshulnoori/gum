{androidenv}:
# The Android SDK the ftc module needs: compileSdk 30 and AGP 8.13's default build tools. AGP cannot
# install missing packages into the read-only Nix store, so a new compileSdk goes here first.
(androidenv.composeAndroidPackages {
  platformVersions = ["30"];
  buildToolsVersions = ["35.0.0"];
  includeEmulator = false;
  includeNDK = false;
  includeSources = false;
  includeSystemImages = false;
})
.androidsdk
