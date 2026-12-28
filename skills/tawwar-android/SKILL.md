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

## Several chats at once
Other chats, from this or another account, may be working on the same device. Every chat keeps to its own session, so they do not disturb each other.
1. **Name yours before the first command:** the app's name plus three random digits, such as `notes-482`. Put `s:"notes-482"` and `task:"testing the save button"` in **every** command. You then have your own hidden screen and your own queue: a slow command elsewhere does not hold you up.
2. **Look first:** send `{op:"who", s}`. It lists the other sessions, their task, the apps they hold and when they last did something.
3. **An app can be open for one session only.** The first to `launch` it holds it, until `done` or 10 quiet minutes. Your command then answers `busy:true` with `by`, and is not run.
   - Your own test is paused, not failed: see the signs below.
   - Never work around it by stopping or reinstalling that app. `force:true` takes the app over: only when the user says so.
4. **`others` in an answer** means someone else is active now. Do not restart the device, Shizuku or Tawwar, install a new Tawwar, or change system settings until `who` is empty.
5. In `exec`, `$HD` is your display's number. Never look for a display yourself with `dumpsys display`: you could get another chat's.
6. **When you finish or pause for long:** `{op:"done", s}`. It closes your screen and frees your apps.

### Signs that Tawwar is busy with another project
None of these is a fault. Do not repair, reinstall, restart or retry in a loop: put your project on hold.

| What you see | What it means | What to do |
|---|---|---|
| `busy:true` with `app` and `by` | another chat is testing that same app; your command was **not** run | hold |
| `all 4 hidden screens are in use` | four projects are testing now | hold |
| `others` in an answer that has `ok:true` | another project is active, and yours is fine | carry on in your own session |
| `note: Another chat is using this device` | your commands have no session name | add `s` and `task`, then carry on |
| your command stays `new` while another one in `cmds` is `running` | same session name, or Tawwar older than 2.9: one queue for everybody | hold |
| your command stays `new` and nothing is `running` | not another project: the device is offline | see Problems in `references/COMMANDS.md` |

**On hold means:**
1. Tell the user once, in their language: "Your project X is waiting: Tawwar is working on Y (its task). I will go on when it finishes."
2. Do the work that needs no device: code, build, review.
3. Send `who` every 3 to 5 minutes. If you can schedule a message to yourself, use that instead of sitting in the chat.
4. When the app is no longer in anyone's `apps`, send the held command again and go on by yourself; the user does not have to ask.
5. Still busy after 30 minutes: tell the user who holds it and let them choose. Only they can say `force:true`.

There are at most 4 hidden screens. This needs Tawwar 2.9 (`agent` in `status/agent`); with an older one there is one queue and one screen for everybody, so let only one chat test at a time.

Each Claude account needs its own bridge for the device; all signed-in accounts stay connected at the same time.

## Storage
The bridge cleans itself: when its files pass 700 MB, the oldest go for good until 450 MB is left. The last screenshot, files that a waiting command needs and anything from the last 2 hours stay. So keep nothing on it that is needed later.
- Send files with `once:true`: they leave the bridge once they are on the device.
- `storage` shows how full it is. `clean` deletes older files at once: ask the user first.

## Rules
- Test only on the hidden screen (`d:"v"`). Use the user's own screen only when they ask.
- Never launch an app that the user has open: it would move off their screen. Check `topResumedActivity` first.
- No sound during tests: it plays on the user's speaker.
- Never install what they did not ask for, or read other apps' private data. Ask before anything that sends messages, pays, deletes or changes account or security settings.
- Never turn accessibility services on or off yourself; the user does that.
