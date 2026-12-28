# Tawwar for Android (طوّر): beta

Ask Claude for an Android app, and it builds it, installs it on **your own** phone or tablet, and tests it on a hidden screen while you keep using the device.

> **Beta.** Used daily for 5 days on one device, a Lenovo Idea Tab 5G with Android 16: 1,859 commands, 96% succeeded. It is meant for Android 11 and later, but no other device has been tried, and some makers may block the hidden screen. Reports are welcome in Issues.

## Read this first
Tawwar gives Claude **ADB-shell rights on your device**, through Shizuku. That is enough to install and remove apps, read the screen, and tap and type.

- Whoever owns the bridge page controls the device. Only paste a link to a bridge that **you** made in **your own** account.
- Never share your bridge page.
- One bridge per device.
- After each restart of the device, Shizuku has to be started again. Tawwar tells you when Claude is waiting for it.
- To stop: tap "Stop" («وقّف») in Tawwar, or stop Shizuku.

## What you need
- An Android 11+ device, and [Shizuku](https://shizuku.rikka.app/)
- A Claude account that can use skills and artifacts with a database
- To build apps: access to `dl.google.com` in Claude's network settings

## Set up
1. Add this plugin, in one of these ways:
   - Claude Code: `/plugin install tawwar-android --marketplace Revo-Experiences/tawwar-android`
   - Claude app: Plugins > Add > Add marketplace, with this repository's address
   - Or upload the `skills/tawwar-android` folder, zipped, as a skill
2. Tell Claude: "Set up Tawwar on my device". It makes your private bridge and gives you `tawwar.apk` and the bridge link.
3. Start Shizuku, install the APK, and allow it in Shizuku.
4. In Tawwar tap "Accounts" («الحسابات»), paste the link, and sign in with the **email code**. Google sign-in does not work inside apps.

## What it runs, sends and stores
- `tawwar.apk` opens your bridge page on claude.ai and runs the commands you or Claude put there, through Shizuku.
- It installs `helper.jar` in `/data/local/tmp/tw`. The helper makes the hidden screen, reads screen elements, and taps and types.
- While idle, it checks the bridge about every 15 minutes, and it stops itself after an hour without use, unless the device is charging.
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

## بالعربي
«طوّر» بيخلي Claude يبني تطبيقات أندرويد ويثبّتها ويجرّبها على جهازك انت، على شاشة مخفية، وانت بتستخدم الجهاز عادي. النسخة تجريبية واتجربت على جهاز واحد. صاحب الجسر بيتحكم في الجهاز، فما تلصقش رابط من حد تاني.

## License
MIT for this project's code. Bundled libraries: [THIRD_PARTY.md](THIRD_PARTY.md). Not affiliated with Anthropic, Google or Shizuku.
