{
  mkShell,
  androidSdk,
  gitHooks,
  jdk21,
  treefmt,
}:
mkShell {
  name = "gum";

  packages =
    [
      androidSdk
      jdk21
      treefmt
    ]
    ++ gitHooks.enabledPackages;

  # Gradle and AGP find the JDK and the SDK through these, so no local.properties is needed.
  shellHook = ''
    export JAVA_HOME="${jdk21.home}"
    export ANDROID_HOME="${androidSdk}/libexec/android-sdk"
    export ANDROID_SDK_ROOT="$ANDROID_HOME"
    ${gitHooks.shellHook}
  '';
}
