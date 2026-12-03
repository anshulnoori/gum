{
  run,
  lib,
  writeShellApplication,
  commitizen,
  gitleaks,
  gitMinimal,
  treefmt,
}: let
  # gitleaks runs git, which a hook started by a GUI Git client may not have on PATH.
  gitleaksStaged = writeShellApplication {
    name = "gitleaks-staged";
    runtimeInputs = [gitleaks gitMinimal];
    text = "gitleaks git --staged --redact=100 --no-banner --no-color";
  };
in
  # Installed into .git/hooks when the dev shell starts.
  run {
    src = ../.;
    hooks = {
      # Conventional Commits: <type>(<scope>): <summary>.
      commitizen = {
        enable = true;
        entry = "${lib.getExe commitizen} check --allow-abort --allowed-prefixes Merge Revert --commit-msg-file";
        stages = ["commit-msg"];
      };
      gitleaks = {
        enable = true;
        name = "Gitleaks";
        entry = lib.getExe gitleaksStaged;
        pass_filenames = false;
        always_run = true;
        stages = ["pre-commit"];
      };
      treefmt = {
        enable = true;
        package = treefmt;
        stages = ["pre-commit"];
      };
    };
  }
