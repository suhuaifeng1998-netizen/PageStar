# Build notes

Android uses JDK 17, SDK 36 and Gradle 8.13. Run ./gradlew :app:assembleDebug from android. Release packages require your own signing key. The original package signature is required to upgrade an existing installation.

Windows x64 uses Node 24 and pnpm. From desktop install dependencies with pnpm install and run pnpm --filter @manga-reader/desktop dist --win nsis --publish never. Use the pinned Electron runtime and rebuild better-sqlite3 for Electron. The NSIS installer is the only Windows distribution.

Run scripts/release.py with the component, staging directory and numeric revision after testing. The staging directory must be outside this repository. Sign the exact manifest.json bytes using RSA SHA-256 PKCS#1 v1.5, Base64 signature in manifest.sig. An independent build must replace the embedded public verification key and repository identifier on both clients. No signing keys belong in git. Publish the release assets before pushing update metadata.
