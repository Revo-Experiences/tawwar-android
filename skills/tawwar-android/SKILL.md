---
name: tawwar-android
description: Build, install, test and fix Android apps on the user's own phone or tablet through the «طوّر» (Tawwar) app and a private bridge page. Use when the user says طوّر, wants an Android app built or tested on their device, or wants to connect a new device or account.
---

# Tawwar: develop apps on the user's own Android device

Works with any Claude account and is meant for any device with Android 11 or later. Reply in the user's language, short and plain.

## Pieces
- **Tawwar app** (`tawwar.apk`, package `dev.tawwar.app`, source in `tawwar/`): keeps a hidden page open on the user's bridge and runs its commands on the device.
- **Bridge**: a private artifact in the user's own account, made from `bridge-page.html`. Each device needs its own bridge: two devices on one bridge would both run every command.
- **Shizuku** (free, Google Play): gives Tawwar ADB-shell rights. It stops after every restart of the device.
- **Helper** (`helper/`): ships inside Tawwar and installs itself. It makes a hidden screen of the same size as the device's own and drives apps on it.

Read `references/COMMANDS.md` before you send commands.

## First-time setup (once per device)
1. Check for an existing bridge: `list_artifacts` with query «جسر طوّر». If it is for this device, go to step 5.
2. Publish `bridge-page.html` as `index.html` with `publish_files`, title «جسر طوّر» plus the device's name, icon `tablet`, and these capabilities:
   `{"assets":{},"db":{"rules":[{"path":"cmds","read":"owner","write":"owner"},{"path":"results","read":"owner","write":"owner"},{"path":"status","read":"owner","write":"owner"},{"path":"wake","read":"owner","write":"owner"}]}}`
3. Send the user `tawwar.apk` and the bridge's link.
4. The user does these steps:
   - Install Shizuku and start it: turn on Developer options and Wireless debugging, then follow Shizuku's pairing steps.
   - Install `tawwar.apk`, open it, and allow it in Shizuku.
   - Tap «الحسابات» ("Accounts" in English; «رابط الجسر» on an old WebView), paste the link, and sign in to claude.ai with the account that owns the bridge. If no sign-in page shows, tap «صفحة الدخول». Google blocks its sign-in button inside apps: the same Gmail address with «Continue with email» opens the same account.
5. Read `status/agent`. The device is ready when `t` is under 3 minutes old and `shizuku` is `ok`.
6. Send a `hello`, then a `display` step. Tell the user it is connected only after both answer.

Tell the user once: whoever owns the bridge controls the device, so never paste someone else's link and never share the bridge page.

## Building (no Gradle)
1. `bash scripts/setup_sdk.sh` once per session. It needs dl.google.com. If that is blocked, a person on a paid plan can allow it on claude.ai under Settings > Capabilities.
2. Signing key: ask whether the user has `android-key.jks` from before. If they do, put it at `~/android-key.jks`. If not, run `bash scripts/new_key.sh` and send them the file to keep privately. Without the same key, later versions cannot update the app.
3. Project layout: see `templates/hello`. minSdk 30, targetSdk 36. Pad for system bars.
4. `bash scripts/build.sh <project> out.apk`. Raise `versionCode` for each release.

`tawwar.apk` is signed with its publisher's key. If you change Tawwar's source for a user, the old one must be uninstalled first and set up again, because their key differs. After a change in `helper/`, run `scripts/build_helper.sh helper tawwar/assets/helper.jar` (full paths) and raise `VERSION`.

## Working on a request
1. Say in one line what you will build. Write `wake/req` if the device is offline, and build meanwhile.
2. Install, then test on the hidden screen: open the app, read the tree, click by name, take a `shot` for looks, and check `logcat` for crashes.
3. Send one `notify` when it is ready, and say what was and was not tested.

The app has Arabic and English: name its buttons in the language the user sees. Every new text needs both: write it as `L.s("Arabic")` and add its English in `L.java`.

## Several accounts
Each Claude account needs its own bridge for the device. All signed-in accounts stay connected at the same time and share one command queue: the user never has to switch. Another chat or account may be testing on the same hidden screen, so give command ids random last digits, and look at the newest `cmds` before a long test.

## Storage
The bridge holds 1 GB. APKs and screenshots fill it, and then nothing can be uploaded.
- Send files with `once:true`: they leave the bridge once they are on the device.
- Run `storage` at the start of a long job. Above about 80%, tell the user how much `clean` would free and run it only after they agree: deleted files do not come back.

## Rules
- Test only on the hidden screen (`d:"v"`). Use the user's own screen only when they ask.
- Never launch an app that the user has open: it would move off their screen. Check `topResumedActivity` first.
- No sound during tests: it plays on the user's speaker.
- Never install what they did not ask for, or read other apps' private data. Ask before anything that sends messages, pays, deletes or changes account or security settings.
- Never turn accessibility services on or off yourself; the user does that.
