# Desktop releases

Use the remote branch containing both `.github/workflows/build.yml` and the release sources. Check `packageVersion` in `composeApp/build.gradle.kts` on that branch. The tag is `v` followed by the packaged version, for example `v2.0.0`. A dispatch never includes uncommitted local changes.

## Publish to GitHub

The following commands change the public repository. Choose **one** route for a new version, after release approval. Replace `master` and the version if needed.

```sh
# Public pre-release, without changing Latest. Pushing the version tag also runs this route.
gh workflow run build.yml -R Ayagikei/LifeUp-Desktop --ref master -f tag_name=v2.0.0
```

```sh
# Direct stable release marked Latest, only if this version has not been released yet.
gh workflow run build.yml -R Ayagikei/LifeUp-Desktop --ref master -f tag_name=v2.0.0 -f latest=true
```

Dispatch starts an asynchronous build. It is not a dry run. On success the release job creates the tag at the run's commit if needed. It does not move existing tags. If a run failed during upload, inspect the Releases page for a partial draft before retrying.

## Verify and promote

Check the workflow's commit and the release assets. Expect a Windows MSI, separate macOS x64 and arm64 DMGs, and an amd64 Debian package. The workflow checks the bundled JVM architecture on each macOS runner and signs + notarizes both macOS DMGs via `scripts/notarize-macos.sh` when running in `Ayagikei/LifeUp-Desktop`. Windows code signing is not configured yet.

```sh
# Build and verify macOS signing/notarization on Actions without publishing a Release:
gh workflow run build.yml -R Ayagikei/LifeUp-Desktop --ref master -f tag_name=v2.0.0 -f publish=false
```

```sh
gh release view v2.0.0 -R Ayagikei/LifeUp-Desktop --json url,isDraft,isPrerelease,assets --jq '{url,isDraft,isPrerelease,files:[.assets[]|{name,size}]}'
```

## macOS signing and notarization

Official releases from `Ayagikei/LifeUp-Desktop` are signed with Hardened Runtime (`composeApp/entitlements.plist`) and notarized using `xcrun notarytool` + `xcrun stapler` (via `scripts/notarize-macos.sh`):

- **Team**: `Guangzhou Xilu Software Studio` (`CKBP82ZBJ4`)
- **Certificate**: `Developer ID Application` (G2 Sub-CA), ID `9VRNXZFC3X`
- **SHA-1 Fingerprint**: `A307A6A39281E57767F13304DF75CD11416DFAE1`
- **Expires**: `2028-02-01` (renew and rotate `MACOS_CERT_P12_BASE64` before expiry)
- **Notary API Key ID**: `8TQFRKYJ7K`

Required GitHub Actions Secrets on `Ayagikei/LifeUp-Desktop` (never store secret values in git):

1. `MACOS_CERT_P12_BASE64` — base64-encoded Developer ID Application `.p12`
2. `MACOS_CERT_PASSWORD` — `.p12` export password
3. `MACOS_SIGNING_IDENTITY` — `Developer ID Application: Guangzhou Xilu Software Studio (CKBP82ZBJ4)`
4. `ASC_KEY_ID` — App Store Connect API Key ID (`8TQFRKYJ7K`)
5. `ASC_ISSUER_ID` — App Store Connect Issuer ID
6. `ASC_PRIVATE_KEY` — `.p8` private key contents

Forks without any of these secrets skip macOS signing and remain buildable; partial configuration fails fast. On `Ayagikei/LifeUp-Desktop`, missing secrets fail the macOS job to prevent accidentally publishing unsigned binaries.

To sign and notarize locally on macOS (auto-detects the keychain identity and uses `xcrun notarytool` env vars or local `asc` credentials):

```sh
./gradlew packageDistributionForCurrentOS --stacktrace
./scripts/notarize-macos.sh
```

To promote an approved pre-release, keep the verified binaries and edit the existing release instead of dispatching a second build:

```sh
gh release edit v2.0.0 -R Ayagikei/LifeUp-Desktop --prerelease=false --latest
```

## Desktop update notification

GitHub Releases do not trigger the desktop update notification. For a stable release, publish the versioned Windows ZIP mirror from the released MSI, verify the extracted MSI against the GitHub asset, update the Windows link in `LifeUp-Wiki` (`docs/zh-cn/guide/api_desktop.md`), then wait for the published page to serve the new link. Only then update the desktop version manifest and verify its version code and localized download pages. Do not perform these steps for a pre-release.
