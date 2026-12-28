# Commands

Use the artifact db tools with the bridge's slug.

- **Online?** `db_get status/agent` → `{agent, shizuku, t, model, sdk}`.
- **Wake:** read `wake/req`, then set `{t:<now ms>, done:false}` (with `ifVersion` if it exists). Tawwar checks about every 15 minutes; the user can also open the app.
- **Send:** `db_write` set `cmds/c<13-digit ms>` = `{op, ..., s:"<your session>", task:"<what you do>", status:"new", t:<ms>}`. A session's commands run in id order; different sessions run side by side (see SKILL.md, "Several chats at once").
- **Answer:** `db_get results/<same id>` after a few seconds.

| op | fields | what it does |
|---|---|---|
| `hello` | | versions and Shizuku state |
| `who` | | the other chats at work: session, task, apps they hold |
| `done` | | ends your session: closes its screen, frees its apps |
| `h` | `req`, `timeout?` | helper command, below; a picture comes back as `asset` (use `read_asset`) |
| `exec` | `cmd, timeout?` | shell command as the ADB user |
| `install` | `asset, once?` | installs an APK; `once:true` then removes the file from the bridge |
| `push` | `asset, path, once?` | writes an uploaded file on the device |
| `storage` | `days?` | how full the bridge is, and how much is older than `days` (2) |
| `clean` | `days?` | deletes now files and screenshots older than `days` for good; ask the user first |
| `notify` | `title, text, pkg?` | notification; opens `pkg` |
| `logcat` | `lines?, filter?` | e.g. `"AndroidRuntime:E *:S"` |
| `crash` | | Tawwar's own last crash |

**Install:** `base64 -w0 app.apk > app.txt`, `upload_asset` it, then `{op:"install", asset:<opaque_id>, once:true}`.

## Helper: `{op:"h", req:{cmd:"run", d:"v", steps:[...]}}`

| step `cmd` | fields |
|---|---|
| `display` | makes the hidden screen in the device's own size (`w,h,dpi` to override) |
| `launch` | `pkg`, `component`, or `url` + `pkg` |
| `click` | `text`, `id` or `i`; waits up to 3 s for it (`wait` ms to change) |
| `type` | `text`, `into:{text/id/i/edit}` |
| `wait` | `text`/`id`, `gone?`, `timeout` ms |
| `scroll`, `tap`, `swipe`, `key`, `sleep` | `dir` / `x,y` / `x1,y1,x2,y2,ms` / `key` / `ms` |
| `tree`, `shot`, `look` | elements / picture / both |
| `back`, `home`, `enter`, `recents` | those keys |
| `close` | removes the hidden screen |

`run` answers with the element tree. Its coordinates are for the hidden screen, whose size `display` returns.

**After a test**, remove the app's task from the hidden screen:
`tid=$(am stack list | grep -o 'taskId=[0-9]*: PKG' | grep -o '[0-9]*' | head -1); [ -n "$tid" ] && am stack remove $tid`

## Problems
- `the hidden screen is empty`: the hidden screen was made again, for example after 30 idle minutes. Launch the app again.
- The tree shows only one `WebView`: the app draws its screen as a web page and hides its elements. Use `shot` and `tap` with coordinates.
- `$(( ))` in `exec` may be 32-bit: do not do sums on ms timestamps there.
- Commands stay `new` and `status/agent.t` stops: Tawwar notices within about 5 minutes and reconnects by itself. If it does not, ask the user once to tap «إعادة الاتصال» ("Reconnect").
- `shizuku_not_running`: usual after a restart of the device. Tawwar shows one notification there; ask the user once to start Shizuku, then send the command again.
- `timed out after … ms`: the command was stopped; `out` holds what it printed. Send a larger `timeout`.
- `busy:true`: another project is testing that app. Not a fault: put yours on hold as SKILL.md says.
- `all 4 hidden screens are in use`: wait for a session to finish. A named one closes after 20 quiet minutes.
- App says «مفيش رد»: the signed-in account does not own that bridge.
- `helper did not start`: `exec cat /data/local/tmp/tw/helper.log`. Some makers restrict hidden displays; if it can't be created, tell the user and ask before using their screen.
