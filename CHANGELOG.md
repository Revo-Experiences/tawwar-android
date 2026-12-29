# Changelog

## 0.5.2
- The bridge page compares version numbers correctly, so Tawwar 2.10 and later keep the fast connection and separate queues

## 0.5.1
- Icon, clearer install steps, and guides in English and Arabic

## 0.5.0 (Tawwar 2.9.0)
- Several chats at once: each has its own hidden screen and queue, sees who else is working, and cannot take an app that another chat is testing
- The bridge cleans itself: past 700 MB, the oldest files go until 450 MB is left

## 0.4.0 (Tawwar 2.8.0)
Fixes for what went wrong in 1,859 real commands:
- `click`, `type` and `scroll` wait up to 3 seconds for their element, and when it is not there they say what is on the screen (over 40% of all failures)
- When Shizuku has stopped, the device shows one notification that opens it
- The first screenshot waits until the app has drawn something
- A shell command that runs out of time is now reported as failed; before, it said `ok`
- The bridge no longer fills up: single-use files (`once`), and `storage` and `clean` to see and free space
- `back`, `home`, `enter` and `recents`, and clearer messages for a wrong command

## 0.3.0 (Tawwar 2.7.0)
- Several Claude accounts, each with its own bridge and its own remembered sign-in, all connected at the same time: no switching
- Accounts screen with names; a wrong sign-in can be replaced without touching the other accounts
- Stays connected while the screen is on, and for an hour after

## 0.2.0 (Tawwar 2.5.1)
- Arabic and English, in the app, the widget and the bridge page
- Says plainly when the connection is lost or there is no internet
- Reconnects by itself: when the internet returns, and when the bridge page goes quiet
- Stays connected while the device is charging

## 0.1.0 (Tawwar 2.4.2)
- First version: any bridge link, any screen size, helper included in the app
