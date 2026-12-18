# Healthchecks.io Android widget specification

The widget answers two questions at a glance. Is the project healthy? Which checks need attention?

Open [the interactive preview](preview.html) locally in a browser. It uses fictional data. The layout, counting rules and refresh intervals below are proposed defaults.

## Project setup and QR import

1. Enter a project label. In Healthchecks.io [Project Settings](https://healthchecks.io/docs/api/), create a read-only API key for that project.
2. Show a masked **Read-only API key** field with **Paste** and **Scan QR code** actions. Manual entry remains available.
3. For transfer from a computer, use a trusted offline QR generator on that computer. Encode only the plain-text key. Keep the code private and close it after scanning. Anyone who can scan it can read the key.
4. **Scan QR code** opens the [Google code scanner](https://developers.google.com/ml-kit/vision/barcode-scanning/code-scanner) in QR-only mode. Trim surrounding whitespace and reject empty, multiline or URL payloads locally. Never open a scanned link or use it to choose the API host. Canceling, invalid input or an unavailable scanner leaves the previous field intact and paste available.
5. A successful scan fills the masked field. **Test connection** sends the key only to the fixed Healthchecks.io checks endpoint described below. Show the check count on success, including zero. On failure, distinguish rejected credentials from connection errors without displaying the key. Editing the key invalidates the test.
6. Offer the project notification toggle, off by default. Enable **Add widget** after a successful test. Save credentials only on confirmation. Discard unsaved input on cancellation. Never log the QR payload or save a scan image.

## Navigation

Start each widget on **Summary**. Show one 48 dp wide button spanning the full widget height, including the footer. Center the double chevron vertically on a contrasting strip (#304541). On Summary, place `>>` on the right with the TalkBack label “Show details”. On **Details**, place `<<` on the left with the label “Show summary”. One tap switches views immediately using the same cached snapshot. Save the choice per widget ID across refreshes, resizing and restarts.

[Android reserves horizontal swipes for home screen navigation](https://developer.android.com/develop/ui/views/appwidgets/overview#gestures). Leave that gesture to the launcher. Use a native vertically scrolling collection for Details. Only rows scroll. The edge button and footer stay visible. If horizontal paging is essential, offer the same two views in a companion activity with swipe left for Details and right for Summary. The preview demonstrates this optional gesture.

## Layout and appearance

Target 4 × 3 launcher cells. Size by available space since cells vary. Aim for 320 × 240 dp or larger. Use a rounded charcoal surface (#12211F), 16 dp side padding, 48 dp controls and a persistent footer with project name, last successful update in local time and a refresh button. Include the date for older results.

- **Summary** centers a status icon, bold 24 sp headline and 14 sp breakdown. Green (#74E6AE) with a check mark means healthy. Amber (#FFCE77) with an exclamation mark means attention. Coral (#FF978E) with an exclamation mark means a failure. Neutral gray (#BCCDC7) marks inactive or unavailable data.
- **Details** shows a left-aligned name and right-aligned colored status word in each row. Sort down, grace, unknown, new, up, paused, then alphabetically within each group. Use the slug for unnamed checks. Keep status text visible and truncate long names with an ellipsis. Use at least 48 dp per row. Show part of the next row when space permits.
- **Compact sizes** hide the decorative icon first, then shorten the headline to “4 of 6 OK”. Allow text to wrap at large font sizes. Keep both controls and the timestamp accessible. Test TalkBack announcements for selected view, full check names, status, last update and refresh. Never rely on color alone.

## Counting rules

Use the [Healthchecks Management API v3](https://healthchecks.io/docs/api/) status field. Count only `up` as OK. Exclude `paused` from the denominator and show its count separately. Include `new` and unknown states so unverified checks cannot produce an all-clear. A running check retains its reported status.

| API status | Row label | Summary effect |
| --- | --- | --- |
| down | Down | Coral, highest priority |
| grace | In grace | Amber |
| unrecognized | Unknown | Amber |
| new | Awaiting first ping | Amber |
| up | OK | Green if all active checks are up |
| paused | Paused | Neutral, excluded |

For six up, show **All checks are OK** and “6 active checks”. For four up, one down and one in grace, show **4 of 6 checks are OK** and “1 down · 1 in grace”. For four up and two paused, show **All active checks are OK** and “4 active · 2 paused”. Use singular forms for one check. For zero active checks, distinguish **All checks paused** from **No checks**. Both are neutral.

## Data and recovery

1. Configure each widget with a project label and project-specific read-only key. Store credentials in app-private storage protected by Android Keystore. Keep secrets out of logs, widget views and intents.
2. Fetch GET https://healthchecks.io/api/v3/checks/ with the X-Api-Key header on setup, manual refresh and approximately every 15 minutes using WorkManager. [Android can delay periodic work](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work#schedule_periodic_work). The widget and project notifications use the same snapshot. Alerts may arrive late or miss incidents between refreshes. Real-time push delivery is outside this version’s scope.
3. Share a cache and deduplicate requests for widgets using the same credentials. Key rows by unique_key. Replace the snapshot and success time together only on a valid response. Use Kotlin and Jetpack Glance with a LazyColumn for the list.
4. Before first success show “Loading checks…” or “Couldn’t load checks” with retry. On authentication failure show “Check API key” and open configuration on tap. Clear previous project data when changing credentials.
5. On network failure retain the last snapshot and mark “Refresh failed” with its timestamp. At the first render after 30 minutes without success, replace the headline with neutral “Data is stale”, label the previous count as historical, and mute list colors with a persistent stale footer. Schedule a delayed redraw at expiry and recheck age on every render. Android may delay the redraw.

## Optional project notifications

Offer “Notify when checks aren’t OK” in project settings, off by default. Request [notification permission on Android 13 and later](https://developer.android.com/develop/ui/compose/notifications/notification-permission) when enabled. If blocked, show a link to notification settings and keep the widget working.

When enabled and permitted, request a fresh snapshot immediately. Evaluate every successful refresh using the same counting rules as Summary. The affected set includes down, grace, new and unknown checks. Exclude paused checks. Persist the previous set by project and check `unique_key` across restarts.

Use one notification per project across all widget instances. Show the project name, the Summary count and affected checks in Details order. Tapping the notification opens that project’s Details screen in the app without changing any widget’s selected view.

> **Production · 4 of 6 checks are OK**  
> Database backup — Down  
> Invoice sync — In grace

Apply the first matching rule on each refresh.

| Condition | Notification behavior |
| --- | --- |
| Refresh failed or cached data became stale | Preserve the previous state. Never infer failure or recovery. |
| No affected checks, including empty or all-paused projects | Clear the notification and reset the affected set. |
| First issue after enabling or recovery, or any newly affected check | Alert once for the project, even if several checks fail together. |
| An affected check enters grace from new or unknown, or enters down from any other state | Alert again using the same notification. |
| Other changes, including partial recovery | Update a visible notification silently. Keep a dismissed notification dismissed. |
| Identical results | Do nothing. |

Save the latest affected set after each successful evaluation. Disabling alerts clears the notification and resets the saved set for that project. Dismissing a notification leaves monitoring enabled.

## Acceptance checks

- Scan a test key and verify the field stays masked. Confirm no request occurs until **Test connection**. Verify scan and paste produce the same count and editing the key requires a new test.
- Try a ping URL, an empty payload, cancellation and an unavailable scanner. Confirm the previous input survives, no link opens and paste still works.

- With two widgets for one project, simulate healthy → grace → unchanged → down → offline → healthy. Expect one alert for grace, a second alert for down in the same notification, and removal on recovery. Verify denied permission leaves both widgets usable.
- Enable alerts during an outage. Confirm one alert, dismiss it, restart the app and refresh unchanged data. Expect no repeat. Fail another check and verify a new alert opens the correct project.
- Recover one of two failed checks and confirm a silent count update. Pause the remaining failed check and verify removal. Disable notifications and confirm future failures update only the widget.
- Tap near the top, center and bottom of the right edge to open Details and the left edge to return. Confirm the button stays fixed while scrolling and never covers refresh.
- Switching views offline makes no request. Two widgets can keep different selections.
- A horizontal swipe navigates the launcher. Vertical scrolling reaches the last of 100 checks without moving the footer.
- Verify every example above plus a single new check, an unknown status and a successful empty response. Counts match the list after each update.
- Simulate timeout, rejected credentials, delayed background work and recovery. No failed request advances the success time. A successful refresh clears stale messaging.
- Resize on two launchers and test large text, long names and TalkBack. Status words and controls stay usable.
