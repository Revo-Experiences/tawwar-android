# Privacy

Tawwar has no server, no analytics and no ads. Its authors receive nothing from your device.

**Where data goes.** Commands and results pass through a bridge page: a private artifact in your own Claude account. It stores commands, their text results, screenshots, uploaded APK files, and the device's model, Android version and last-seen time.

**What is captured.** Only what a command asks for: screenshots and on-screen text (normally of the hidden test screen), shell output and logs. Logs and shell output can contain personal information from your device.

**On the device.** Tawwar keeps your claude.ai sign-in in its own private browser storage, your recent bridge links, and simple counters. It never sees your password.

**How long.** When the files on the bridge pass 700 MB, it deletes the oldest screenshots and files until 450 MB is left. Everything else stays until you delete it or delete the artifact. Uninstalling Tawwar removes what it keeps on the device, except its helper file in `/data/local/tmp/tw`.

Anthropic handles what is stored in your Claude account under its own privacy policy.
