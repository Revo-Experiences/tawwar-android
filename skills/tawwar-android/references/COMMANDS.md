# Commands

Use the artifact db tools with the bridge's slug.

- **Online?** `db_get status/agent` → `{agent, shizuku, t, model, sdk}`.
- **Wake:** read `wake/req`, then set `{t:<now ms>, done:false}` (with `ifVersion` if it exists). Tawwar checks about every 15 minutes; the user can also open the app.
- **Send:** `db_write` set `cmds/c<13-digit ms>` = `{op, ..., status:"new", t:<ms>}`. Commands run in id order.
- **Answer:** `db_get results/<same id>` after a few seconds.

| op | fields | what it does |
|---|---|---|
| `hello` | | versions and Shizuku state |
| `h` | `req`, `timeout?` | helper command, below; a picture comes back as `asset` (use `read_asset`) |
| `exec` | `cmd, timeout?` | shell command as the ADB user |
| `install` | `asset` | installs an APK |
| `push` | `asset, path` | writes an uploaded file on the device |
| `notify` | `title, text, pkg?` | notification; opens `pkg` |
| `logcat` | `lines?, filter?` | e.g. `"AndroidRuntime:E *:S"` |
| `crash` | | Tawwar's own last crash |

**Install:** `base64 -w0 app.apk > app.txt`, `upload_asset` it, then `{op:"install", asset:<opaque_id>}`.

## Helper: `{op:"h", req:{cmd:"run", d:"v", steps:[...]}}`

| step `cmd` | fields |
|---|---|
| `display` | makes the hidden screen in the device's own size (`w,h,dpi` to override) |
| `launch` | `pkg`, `component`, or `url` + `pkg` |
| `click` | `text`, `id` or `i` |
| `type` | `text`, `into:{text/id/i/edit}` |
| `wait` | `text`/`id`, `gone?`, `timeout` ms |
| `scroll`, `tap`, `swipe`, `key`, `sleep` | `dir` / `x,y` / `x1,y1,x2,y2,ms` / `key` / `ms` |
| `tree`, `shot`, `look` | elements / picture / both |
| `close` | removes the hidden screen |

`run` answers with the element tree. Its coordinates are for the hidden screen, whose size `display` returns.

**After a test**, remove the app's task from the hidden screen:
`tid=$(am stack list | grep -o 'taskId=[0-9]*: PKG' | grep -o '[0-9]*' | head -1); [ -n "$tid" ] && am stack remove $tid`

## Problems
- The tree shows only one `WebView`: the app draws its screen as a web page and hides its elements. Use `shot` and `tap` with coordinates.
- `$(( ))` in `exec` may be 32-bit: do not do sums on ms timestamps there.
- Commands stay `new` and `status/agent.t` stops: Tawwar notices within about 5 minutes and reconnects by itself. If it does not, ask the user once to tap «إعادة الاتصال» ("Reconnect").
- `shizuku: not_running`: ask the user once to start Shizuku.
- App says «مفيش رد»: the signed-in account does not own that bridge.
- `helper did not start`: `exec cat /data/local/tmp/tw/helper.log`. Some makers restrict hidden displays; if it can't be created, tell the user and ask before using their screen.
