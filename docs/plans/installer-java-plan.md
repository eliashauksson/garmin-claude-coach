# Installer plan: a fixed, checked Java

Planned by: Opus 5.6, 2026-12-24
Estimated time: building about 10 min, checks about 25 min, with 6 min per test run on GitHub
Approved by user: 2026-12-24
Based on: `main` at a4e8a04

## Goal

Both installers request the latest Java 21 from `api.adoptium.net` and would unpack an altered download undetected.
On 2026-12-24 Adoptium took the server offline after secrets leaked from its build system.
Since then, new installations and the installation test required for every release have failed.

Pin Java to a GitHub release and use the archive only if its SHA-256 matches the value in the installer.
New installations and the app's own update read both scripts from `main`, so merging and pushing this step repairs them without a release.

## Decided in this plan

1. Use Eclipse Temurin JRE **21.0.13.1+2**, published 2026-11-18, five weeks before the incident.
   Download from `https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/<file>`.
   Make no requests to `api.adoptium.net`.
2. For Windows on ARM use **21.0.12.1+1** with tag `jdk-21.0.12.1%2B1`. No newer JRE exists for it. The old URL would return the same file.
3. Embed each checksum. Fetching it alongside the archive would let anyone who can replace both defeat the check.
4. If verification fails or cannot run, stop before unpacking or replacing anything. Allow no bypass.
5. Keep the app's existing Java as today.

## The files

| System | File | SHA-256 | Confirmed by |
| --- | --- | --- | --- |
| Linux x64 | `OpenJDK21U-jre_x64_linux_hotspot_21.0.13.1_2.tar.gz` | `18f44fab9065217f3ba61d0eef8a7b5f3c3713aa7293001b0d4ac10ede3850f0` | GitHub (unchanged since 2026-11-18), nixpkgs (2026-11-19/20), Adoptium's Dockerfile (2026-11-21) |
| Linux aarch64 | `OpenJDK21U-jre_aarch64_linux_hotspot_21.0.13.1_2.tar.gz` | `52bc58323d9266538a6361a3cf8365fc1186dd9510d7f33f623681c4aabb7e72` | GitHub (2026-11-21), Adoptium's Dockerfile (2026-11-21) |
| Windows x64 | `OpenJDK21U-jre_x64_windows_hotspot_21.0.13.1_2.zip` | `e15ee1e54a5a3b38027a09cedfa87bc3348d7dd3ce50866dd3d9671d7fffc6c1` | GitHub (2026-11-20), Scoop (2026-11-20) |
| Windows aarch64 | `OpenJDK21U-jre_aarch64_windows_hotspot_21.0.12.1_1.zip` | `e82cc17e0bf89a25b0b0ed106d072f2ea420587d0a6870534b71b1dce3ae28c3` | GitHub (2026-08-25) only |

GitHub calculated each checksum at upload. Both nixpkgs and Scoop are independent of Adoptium.
No comparable second source was found for either ARM archive.

## Conventions touched

Code (tests). Each installer must work alone when piped from the web, so Bash and PowerShell cannot share a file.

## What was tried

The gitignored `out/installer-java/trial.sh` ran the Java section of `install.sh` with verification on a small synthetic archive.
It unpacked the correct file. A wrong checksum, a truncated file and no working `sha256sum` each stopped installation without creating a Java folder.
The trial downloaded no Java. PowerShell was unavailable. GitHub will be the first trial of Windows and the real archives.

## Steps

1. In `installer/install.sh`, add `verify <file> <sha256> <name>` beside `download`. Use `sha256sum`, available on every supported Linux.
   Set filename and checksum beside `JAVA_ARCH` in the processor `case`. Download from GitHub and verify before unpacking.
   On failure tell users the file differs from what this installer expects, it was unused and they should try again later.
2. Mirror this in `installer/install.ps1`. Use `Get-FileHash -Algorithm SHA256` (PowerShell 5.1 on every supported Windows)
   and compare case-insensitively.
3. Beside the versions in both scripts, briefly explain what to update and how to confirm checksums.
4. In `.github/workflows/release.yml`, add “An altered Java is refused” before “Install” on both systems in `smoke-test`.
   Copy the installer outside the repository so it cannot find `target/garmin-coach.jar`. It must stop before needing the jar.
   Change the checksum's last digit in the copy. Run it with `GARMIN_COACH_DIR` pointing to an empty temporary directory.
   Fail unless the installer exits with an error and leaves no `runtime/jre` there.
5. Add the tests below in `test/coach/installers_test.clj`.
6. Codex will document when to upgrade Java in “Making a release” in `docs/development.md`.
   Require independent confirmation (nixpkgs, Scoop) before adding a checksum. Record the open questions below in `STATUS.md`.
   Update `HISTORY.md` after approval. Leave README, user guide and pictures unchanged.

## Tests

Break each test deliberately once.

- In `installers_test`, check that neither script mentions `api.adoptium.net`, every Java URL and filename matches its version,
  each checksum has 64 hexadecimal digits and versions agree except on Windows ARM.
  Check that both scripts verify between download and extraction.
- Extract `verify` from `install.sh` and invoke it with `bash` via `shell/sh` as `conventions_test` invokes git.
  Cover a correct file, a wrong checksum and a missing file.
- Exercise the new workflow step on Windows and Linux.

## Done when

- `make lint` reports 0 warnings, `make test` passes and `shellcheck installer/install.sh` reports nothing new if available.
- Run `gh workflow run release.yml --ref <branch>` on GitHub. It publishes nothing.
  On Windows and Linux the modified installer must reject the archive. The original must install it and the smoke test must pass.

## Risks

- The GitHub run requires pushing the branch before merge. Delete the remote branch afterwards.
- As before, the run covers neither Linux nor Windows on ARM.
- If Adoptium removes the release, new installations will fail until the pinned version changes.

## Out of scope

- How should we protect uv? Both installers still download the latest GitHub release without verification.
- How should existing installations get Java upgrades? The installers never upgrade their Java.
- Release v1.27.0 itself.

## Execute notes

- Step 4 fails "unless the installer exits with an error". `install.ps1` never did: its last `catch` prints "The installation stopped: …" and the
  exit code stays 0. That was left as it is, because the script also runs through `irm | iex` and in the app's own update.
  The Windows step requires the message about the wrong Java and no `runtime\jre` instead. The Linux step also checks the exit code.
