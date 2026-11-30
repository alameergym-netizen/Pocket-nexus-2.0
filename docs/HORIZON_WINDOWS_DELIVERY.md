# Nexus Host development delivery

Windows CI packages the explicit helper files, delivery tools, read-only Android upgrade preflight and documentation after existing loopback tests succeed. The ZIP has an internal SHA-256 manifest and a separate archive hash. Establish the source of the expected SHA-256 separately from the ZIP when verifying publisher provenance. Never distribute CI test fixtures, private settings, token files or a signing key.

For manual setup, extract the inner `NexusHost-dev.zip` into a stable local directory and double-click `PocketNexus.exe` (keep every companion file beside it). The launcher opens the existing dashboard and reports startup failure with the log path. The BAT remains available with `-Console` for diagnostics. Keep your prior helper directory until the new version is verified. Stop the old helper using its tray Quit before starting the candidate. APC1 control remains plaintext and is limited to trusted private networks or an encrypted overlay.

Use a trusted copy of `Stage-NexusHostDev.ps1` with `-Archive` and `-ExpectedSha256` from the corresponding CI run to verify the Windows development archive. With no `-StageRoot`, verification reads the ZIP, its manifest and every file. With `-StageRoot`, it writes a separate versioned directory after verification and refuses to replace a prior stage. An interrupted staging operation leaves any existing installation in place. Starting the companion remains a manual step. Windows CI exercises side-by-side staging and rejects an incorrect ZIP digest, a modified file, a duplicate and an invalid path.

### Per-user development installation

Use the trusted `Install-NexusHostDev.ps1` and `Stage-NexusHostDev.ps1` from the same tested revision in one directory. In Windows PowerShell, pass the ZIP and its expected hash to `Install-NexusHostDev.ps1 -Archive <zip> -ExpectedSha256 <sha256>`. The script installs a version by ZIP hash under `%LOCALAPPDATA%\PocketNexus\NexusHost-dev` and adds a version-specific Start menu shortcut. It runs without elevation. Installation leaves the companion stopped and preserves existing startup, firewall, Vibepollo and Companion settings. The Start menu shortcut starts the normal tray helper directly. Quit the old helper first through its tray menu. Multiple versions can be installed for rollback and use the existing settings for the current Windows user.

Quit the version and turn off its Start with Windows option before running `Install-NexusHostDev.ps1 -Remove -ExpectedSha256 <sha256>`. Removal checks that the installed files still match the original manifest and identifies the exact Start menu shortcut. If an added or changed file is present, move it to a separate folder or restore the original package file before retrying. Companion settings remain under `%LOCALAPPDATA%\ArtemisPocket`. Running the install again with the same archive repairs a missing shortcut for the verified version. CI tests on Windows use an isolated temporary Start menu and installation directory. A production signed installer and a manual desktop launch remain release requirements.

### Development x64 MSI

The Windows MSI job builds an unsigned development package from the verified payload. It installs per user under `%LOCALAPPDATA%\PocketNexus\NexusHost-msi-dev`, registers in Windows Installed Apps, and adds **Pocket Nexus Host Development** to the Start menu. It leaves companion data under `%LOCALAPPDATA%\ArtemisPocket` and keeps the ZIP-based installation path separately available. The MSI provides standard interactive WiX dialogs, an optional launch on Finish and a desktop shortcut; it does not change firewall or startup settings. Silent installation does not launch the companion. Before upgrading or removing a version, quit it from its tray menu and turn off Start with Windows if you configured it to use that version.

The MSI job tests installation, payload hashes, upgrade, downgrade refusal, Start menu and desktop shortcuts, removal and an isolated installed-launcher smoke test that creates the actual dashboard without starting network services. The ZIP test performs the same isolated launch from a staged archive with spaces in its path. Neither substitutes for interactive acceptance on a physical PC. The published CI artifact is a development build. Production code signing and physical desktop acceptance remain part of the release gate.

### Owner-local signing

For an authorized release, use `tools/Sign-NexusHostMsi.ps1` from the trusted checkout. Pass `-Msi` with the verified unsigned installer, its `-ExpectedSha256`, the Windows SDK `-SignTool` path, the `-CertificateThumbprint` from the current user's Personal store, and a new `-OutputMsi` path. Use `-TimestampServer` with an approved HTTPS RFC 3161 service for release signing. Windows verifies the selected signature and timestamp before publishing the separate output file. The result contains the signed artifact and public certificate SHA-256 digests.

CI signs a disposable fixture using a temporary test certificate and uploads the original unsigned development package. Production certificates, signing access and final Windows installer distribution stay with the owner.

Compare two downloaded Android builds on Windows before connecting a device. Run `Test-NexusUpgrade.ps1 -PreviousApk .\previous.apk -Apk .\candidate.apk` with trusted SDK tools on PATH, or supply their paths with `-Aapt` and `-ApkSigner`. Both signatures are verified. The output identifies both packages, version codes and public certificate hashes. Exit code 0 means the current signer set and package match and the candidate version increased. Exit code 2 identifies an incompatible pair. A trusted copy of the actual installed APK or the connected-device preflight below is necessary to assess a specific installation.

Optional Android preflight: from a Windows PowerShell terminal, run Test-NexusUpgrade.ps1 with -Apk and trusted Android SDK paths for -Adb, -Aapt and -ApkSigner. If multiple devices are attached, select -Serial locally. Authorize USB debugging only on your trusted computer. It reads the installed base APK into a temporary directory, verifies both APK signatures and compares package, current signer set and version code. It never calls install/uninstall/clear. It rejects signer mismatch, different package and non-newer version, and does not prove actual installation or settings compatibility. The extracted base APK is deleted in a finally block. Run -SelfTest without a device to test policy. Fresh installs require a separate procedure.

### Optional Windows save preview

From Windows PowerShell, run `Get-NexusSavePreview.ps1 -Ludusavi <path-to-ludusavi.exe> -Action Backup -Game <exact-game-title>` to see which local saves differ from the configured backup. Use `-Action Restore` to compare a configured backup with the live saves. The output shows counts of files and registry keys and flags differing or removed entries without printing paths. The helper runs one preview and disables cloud synchronization and manifest update checks. It uses the local Ludusavi installation and its configuration. Actual backup and restore remain separate actions in Ludusavi. [Ludusavi v0.31.0 CLI](https://github.com/mtkennerly/ludusavi/blob/v0.31.0/docs/cli.md)

### Optional Windows save backup

Close the game and use `Save-NexusGameBackup.ps1 -Ludusavi <path-to-ludusavi.exe> -Game <exact-game-title> -VaultDirectory <existing-folder>`. The companion uses the selected Ludusavi configuration and creates a separate dated ZIP snapshot and mapping for that game in your vault. A Ludusavi restore preview checks the saved file selection and compares it with live data before the snapshot is published. A local SHA-256 receipt records both output files for later comparison. Vault snapshots contain your private saves and paths. Keep them private.

To inspect a snapshot in Ludusavi, select the `NexusSave-*` directory as the restore source and preview the exact game. Restore to live Windows paths remains a deliberate action in Ludusavi. The Windows runtime CI option checks the official pinned Ludusavi 0.31.0 binary against synthetic saves. [Ludusavi backup structure](https://github.com/mtkennerly/ludusavi/blob/v0.31.0/docs/help/backup-structure.md)

G01 remains pending owner signing and physical upgrade/migration checks. Windows production installer, signed distribution, actual GUI validation, encrypted transport and host compatibility remain release work.

### Assemble an integrated development kit

Download the original artifact ZIPs for the ARM64 Foundation APK, Windows Companion and x64 MSI from successful push or manual workflows on the same commit. Keep the outer GitHub ZIPs intact. From a shell with Python 3.10+, GitHub CLI and Android Build Tools, run the command below with the full 40-character commit and the three artifact IDs. On Windows, pass the trusted SDK paths for `--apksigner` and `--aapt` if needed.

```text
python tools/assemble_beta_kit.py --commit COMMIT --android APK_ID apk-artifact.zip --windows ZIP_ID windows-artifact.zip --msi MSI_ID msi-artifact.zip --output Pocket-Nexus-beta.zip
```

The assembler verifies GitHub's archive hashes, the Windows checksums and internal manifest, and the Android package, ABI and signing certificate before publishing the kit. It preserves existing output files. The kit includes the source and run receipts in BUILD.json and file hashes in SHA256SUMS. Compare the APK signing identity with the actual installation before upgrading.
