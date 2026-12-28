# Tawwar for Android (طوّر): beta

**[الشرح بالعربي](README.ar.md)** · [Set up](#set-up-once) · [Use it](#use-it) · [Problems](#if-something-does-not-work) · [Privacy](PRIVACY.md)

Ask Claude for an Android app, and it builds it, installs it on **your own** phone or tablet, and tests it on a hidden screen while you keep using the device.

> **Beta.** Used daily for 5 days on one device, a Lenovo Idea Tab 5G with Android 16: 1,859 commands, 96% succeeded. It is meant for Android 11 and later, but no other device has been tried, and some makers may block the hidden screen. Reports are welcome in Issues.

## Read this first
Tawwar gives Claude **ADB-shell rights on your device**, through Shizuku. That is enough to install and remove apps, read the screen, and tap and type.

- Whoever owns the bridge page controls the device. Only paste a link to a bridge that **you** made in **your own** account.
- Never share your bridge page.
- One bridge per device.
- To stop: tap "Stop" in Tawwar, or stop Shizuku.

## What you need
- An Android 11+ device, and [Shizuku](https://shizuku.rikka.app/) (free)
- A Claude account that can use skills and artifacts with a database
- To build apps: access to `dl.google.com` in Claude's network settings

## Set up (once)
1. **Add the skill to Claude**, in one of these ways:
   - Claude: open [claude.ai/plugins](https://claude.ai/plugins) in a browser (the Android app has no Plugins page). Tap Add > Add marketplace > Add from a repository, paste `https://github.com/Revo-Experiences/tawwar-android`, and tap Sync. Then find "Tawwar for Android" and tap Add. It works in the app afterwards.
   - Claude Code: `/plugin marketplace add Revo-Experiences/tawwar-android`, then `/plugin install tawwar-android@tawwar`
   - Or upload the `skills/tawwar-android` folder, zipped, as a skill
2. **Tell Claude:** "Set up Tawwar on my device". It makes your private bridge and gives you `tawwar.apk` and the bridge link.
3. **Start Shizuku** on the device:
   - Turn on Developer options, then Wireless debugging.
   - In Shizuku tap Pairing. In Wireless debugging choose "Pair device with pairing code" and type the code into Shizuku's notification.
   - Tap Start in Shizuku.
4. **Install `tawwar.apk`**, open it, tap "Allow Claude" and choose "Allow all the time".
5. **Tap "Accounts"**, paste the bridge link, and sign in with the **email code**. Google and Apple sign-in do not work inside apps.
6. Tawwar shows "Connected". Tell Claude, and it checks the connection.

## Use it
Just talk to Claude in the chat, for example:

| You want | Say |
|---|---|
| a new app | "With Tawwar, build me an app that counts my glasses of water, and install it" |
| a change | "Make the button bigger and add a reset" |
| a test | "Try every page and tell me what breaks" |
| a fix | "The app closes when I open Settings. Find out why" |
| a look | "Show me a screenshot of the app" |

- Keep using the device: tests run on a hidden screen, and a notification tells you when it is ready.
- Keep the signing key file that Claude gives you (`android-key.jks`). Without it, a new version cannot update your app.
- After each restart of the device: turn on Wireless debugging and tap Start in Shizuku. You do not pair again.
- To stop, tap "Stop" in Tawwar.

## If something does not work

| You see | Do this |
|---|---|
| Needs Shizuku | open Shizuku and tap Start; if it does not start, turn Wireless debugging off and on |
| Needs permission | tap "Allow Claude" and choose "Allow all the time" |
| No answer | you signed in with an account that does not own the bridge: open "Accounts" and sign in again |
| Connection lost | wait a minute, then tap "Reconnect" |
| Claude says the device is offline | open Tawwar, or wait up to 15 minutes |
| Claude says it waits for another project | another chat is testing the same app; it goes on by itself |

## What it runs, sends and stores
- `tawwar.apk` opens your bridge page on claude.ai and runs the commands you or Claude put there, through Shizuku.
- It installs `helper.jar` in `/data/local/tmp/tw`. The helper makes the hidden screen, reads screen elements, and taps and types.
- While idle, it checks the bridge about every 15 minutes, and it stops itself after an hour without use, unless the device is charging.
- `tawwar.apk` and `helper.jar` are built from the source in this repository; [Build Tawwar yourself](#build-tawwar-yourself) shows how. Claude gives you the APK to install by hand; adding the plugin installs nothing on your device.
- Build scripts download the Android SDK from Google.
- Nothing is sent anywhere else. See [PRIVACY.md](PRIVACY.md).

## Several chats at once
Each chat gets its own hidden screen and queue, up to four, so they work side by side. An app that one chat is testing is held for it: another chat is told who has it, and waits.

## More than one Claude account
Add each account's own bridge link under "Accounts" and sign each one in once. They all stay connected together. Old WebView versions without profiles keep one account at a time.

## Languages
Arabic and English. Tawwar follows the device's language, and a button in its tools row switches it.

## Build Tawwar yourself
The full source of the app and the helper is in `skills/tawwar-android/`. Your own build is signed with your own key, so remove the ready-made one first.

```bash
cd skills/tawwar-android
bash scripts/setup_sdk.sh
bash scripts/new_key.sh
bash scripts/build_helper.sh "$PWD/helper" "$PWD/tawwar/assets/helper.jar"
bash scripts/build.sh tawwar tawwar.apk
```

## Help and security reports
Open an [issue](https://github.com/Revo-Experiences/tawwar-android/issues). Do not post your bridge link in it.

## License
MIT for this project's code. Bundled libraries: [THIRD_PARTY.md](THIRD_PARTY.md). Not affiliated with Anthropic, Google or Shizuku.
