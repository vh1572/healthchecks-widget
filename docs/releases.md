# Android CI and Google Play releases

Configure both GitHub environments **before enabling deployments**. The workflow relies on GitHub environment protection for production approval. A missing environment can be created automatically without protection. Keep all five secrets exclusively in environments so an unconfigured environment has no credentials.

## Bootstrap Google Play

1. Create the Healthchecks app in Play Console with US English (`en-US`) as a supported listing language. The application ID is `io.hcwidget`. For an existing app, confirm that ID and its registered upload certificate.
2. Enroll in [Play App Signing](https://developer.android.com/studio/publish/app-signing). For a new app let Google manage the app signing key. Generate a separate RSA upload keystore with Android Studio's Generate Signed Bundle wizard. Keep a secure backup of the keystore, alias and passwords outside this repository. For an existing app use its registered upload key.
3. For a new listing, build and sign the first release AAB with the wizard and upload it manually to internal testing. The default local version code is 1. Configure testers, complete the listing, content declarations and applicable testing requirements, and obtain production access. Finish any draft release before automation. The workflow requests completed releases on both tracks. Google review and managed publishing can delay availability.
4. In [Google Cloud](https://developers.google.com/android-publisher/getting_started), enable the Google Play Android Developer API and create separate service accounts for internal and production publishing. In Play Console under Users and permissions invite each service account email with access only to this app. Grant app information read access and release access to testing tracks for internal or production release access for production. Generate a JSON key for each account and transfer it securely to its corresponding GitHub environment. Remove temporary copies and rotate credentials according to your organization's policy.

## Configure GitHub

Under Settings → Environments create the following environments on a plan supporting [required reviewers](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments).

- **internal** allows only the `main` branch and needs no reviewers.
- **production** allows only tags matching `v*`. Enable required reviewers, choose the release owners, prevent self-review and disable administrator bypass. Without required reviewers the tag job can publish automatically.

Add these environment secrets to each environment under Settings → Environments. Use the same upload key for both.

| Secret | Value |
| --- | --- |
| KEYSTORE_BASE64 | Single-line Base64 of the binary upload keystore, e.g. output of `openssl base64 -A -in /secure/upload.jks` |
| STORE_PASSWORD | Keystore password |
| KEY_ALIAS | Upload key alias |
| KEY_PASSWORD | Private key password |
| PLAY_SERVICE_ACCOUNT_JSON | Entire raw service account JSON for this track |

Keep secrets out of logs, artifacts and source control. Allow the pinned workflow actions and GitHub-hosted Ubuntu runners. Protect main with required PR reviews and the Android `verify` check. Restrict creation, modification and deletion of `v*` tags to release maintainers. Only tag reviewed main commits since tagged code runs in the protected environment.

## Release procedure

- PRs run debug compilation, unit tests and Android Lint. Pushes to main repeat verification and publish internally. Direct pushes also deploy if allowed.
- Update `versionName` in `app/build.gradle.kts` before merging a new user-visible version. After testing, tag that exact commit with e.g. `git tag v1.1 <tested-sha>` and `git push origin v1.1`. In Actions, review the commit and release notes source before approving the production deployment. This builds a fresh bundle and requests a full production rollout.
- Notes use up to 20 non-merge commit subjects since the previous reachable version tag for production or the previous branch tip for internal. With no baseline they use recent history. Keep subjects public-facing and free of sensitive information. Notes are limited to 500 characters.
- Both tracks share a [deployment queue](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax#jobsjob_idconcurrency) with up to 100 pending jobs. Version codes use UTC seconds since 2020-01-01 at build time inside the serialized job. This assumes synchronized runner clocks and one publishing pipeline. Before adoption check that the highest code ever uploaded is below `$(($(date +%s) - 1577836800))` in Bash. If necessary adjust the epoch before rollout and stay below Play's 2,100,000,000 limit. Avoid parallel manual uploads. Each rerun builds a new version, so check Play Console for a successful release before retrying.
- Download checks artifacts from the Actions run for the debug APK, test results and lint reports (14 days). Release artifacts include the signed bundle, notes and available reports or mappings (30 days). Artifacts are collected even after failures when files exist. The temporary keystore is removed after signing.
