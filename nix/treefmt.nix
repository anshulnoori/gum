{
  projectRootFile = "flake.nix";
  programs = {
    alejandra.enable = true;
    ktfmt.enable = true;
  };
  # 4-space indents, as in Kotlin's own style guide.
  settings.formatter.ktfmt.options = ["--kotlinlang-style"];
}
