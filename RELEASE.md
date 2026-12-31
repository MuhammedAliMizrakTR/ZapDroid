# Release 1.0 “Ani-Girl” checklist

- [ ] Run `testDebugUnitTest` and `assembleDebug` on JDK 17 / Android SDK 37.
- [ ] Run `scripts/fetch-dnscrypt.sh` and verify all three archive hashes.
- [ ] Inspect the universal and ABI-split APKs; keep generated `jniLibs` out of Git.
- [ ] Sign the APK with the release keystore; never commit the keystore or its password.
- [ ] Verify the APK certificate and SHA-256 before uploading.
- [ ] Publish the GitHub release as `1.0 — Ani-Girl` with installation and limitation notes.
- [ ] Merge the pull request only after CI and release artifacts are ready.

The release must remain free of ads, paid features, telemetry, root commands, and hard-coded credentials.
