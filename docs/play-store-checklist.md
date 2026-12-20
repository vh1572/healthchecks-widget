# Healthchecks widget · Google Play deployment checklist

Work through sections 1–4 for the first launch. Repeat sections 5–6 for each release. See the [deployment guide](releases.md) for signing, secret formats and version numbering.

## 1. Confirm eligibility and app identity

- [ ] Complete developer account verification in [Play Console](https://play.google.com/console/). Check the dashboard for production access and testing requirements.
- [ ] Confirm ownership of package ID `io.hcwidget` before the first upload. Create or select its Play listing, enable US English (`en-US`) for generated notes and choose pricing and distribution countries.
- [ ] Check the [target API requirement](https://support.google.com/googleplay/android-developer/answer/11926878) for the submission date. The [app configuration](../app/build.gradle.kts) currently targets API 35. Upgrade and retest if required.

## 2. Prepare the listing and review materials

- [ ] Add the app name, short and full descriptions, category, support email, icon, feature graphic and phone screenshots. Use demo checks and hide API keys, QR codes and private project names.
- [ ] Explain that the app is a home-screen widget. Include the steps to long-press the home screen and choose **Widgets → Healthchecks**, plus the requirement for a read-only Healthchecks.io project key.
- [ ] Publish a public [privacy policy](https://support.google.com/googleplay/android-developer/answer/10144311), enter its URL in Play Console and add an accessible link in the widget setup screen. No in-app policy link was found during this review.
- [ ] Audit API key storage, network requests, cached check data, notification contents and third-party SDK behavior. Complete Data safety, ads, content rating, target audience and remaining App content declarations.
- [ ] In App access, give reviewers widget setup instructions and a working read-only key for a dedicated demo project with synthetic data. Keep it out of the repository, listing and screenshots. Test the instructions on a fresh install.

## 3. Bootstrap signing and internal testing

- [ ] Enroll in [Play App Signing](https://developer.android.com/studio/publish/app-signing). Create a separate upload key or locate the registered one for an existing app. Back up the keystore, alias and passwords securely.
- [ ] For a new app, use Android Studio’s **Generate Signed Bundle** wizard to build a release AAB with the upload key. Upload it manually to internal testing, finish the rollout and resolve any draft or review blockers.
- [ ] Add internal testers, share the opt-in link and verify installation from Play. Check the upload certificate fingerprint in Play Console against the keystore.
- [ ] For an existing app, confirm that the next [automated version code](releases.md#release-procedure) exceeds the highest code on any track.

## 4. Enable automated publishing

- [ ] Enable the [Google Play Android Developer API](https://developers.google.com/android-publisher/getting_started) in Google Cloud. Create separate internal and production service accounts and grant app-specific Play Console permissions for their tracks.
- [ ] Before enabling the [workflow](../.github/workflows/android.yml), create GitHub environments named `internal` for the `main` branch and `production` for `v*` tags only.
- [ ] **Require production reviewers**, prevent self-review and disable administrator bypass. Confirm that the repository plan supports these controls before adding production credentials.
- [ ] Set all five [environment secrets](releases.md#configure-github) in each environment. Use the same upload key and separate service account JSON files. Never commit keys, passwords or JSON credentials.
  - [ ] `KEYSTORE_BASE64`
  - [ ] `STORE_PASSWORD`
  - [ ] `KEY_ALIAS`
  - [ ] `KEY_PASSWORD`
  - [ ] `PLAY_SERVICE_ACCOUNT_JSON`
- [ ] Protect `main`, require the Android `verify` check and restrict `v*` tags to release maintainers.

## 5. Validate the release candidate

- [ ] Set the intended `versionName` in Gradle. Review commit subjects for accuracy and sensitive details because they become public release notes.
- [ ] Confirm compilation, unit tests and Android Lint pass on the PR. Merge to `main` and verify the signed AAB appears on the internal track. Record the tested commit SHA and Play version code.
- [ ] Install from Play and test widget placement, manual key entry, QR import, refresh, offline recovery, optional notifications and widget removal. Test an upgrade from the previous release when available.
- [ ] Resolve blocking pre-launch report findings and review tester feedback.
- [ ] If subject to [new personal account testing requirements](https://support.google.com/googleplay/android-developer/answer/14151465), run a separate **closed test** through Play Console with at least 12 testers continuously opted in for 14 days. Collect feedback, apply for production access and wait for approval. The workflow only publishes to internal and production tracks.

## 6. Publish and verify

- [ ] Confirm production access, countries, pricing, listing and declarations. Check for pending Play Console changes and decide whether to use managed publishing.
- [ ] Tag the tested commit. Replace the example version and SHA before running the commands.

  ```sh
  git tag v1.0 TESTED_COMMIT_SHA
  git push origin v1.0
  ```

- [ ] Verify the production job pauses for approval. Have a second maintainer check the tag, commit and release notes before approving. **Approval builds a new AAB with a higher version code and requests a full production rollout.**
- [ ] Check Publishing overview for review status or changes awaiting publication. Once live, install from a non-tester account and verify the widget works.
- [ ] Monitor Android vitals and user feedback. If a deployment fails, check Play Console before retrying and inspect the Actions artifacts. For a live defect, test a fix internally and release it under a new tag.
