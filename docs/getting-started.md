# From the first reading to the first outage

You can try the whole app with the UPS disconnected. Start there if you’re unsure about a cable, want to see what an alert looks like, or simply want to show someone the dashboard.

## Install and try a power cut

Download the signed APK and matching `.sha256` file from the [latest release](https://github.com/Abdulali97/power-monitor/releases/latest). On Ubuntu, save both files in a new folder and run `sha256sum -c Voltstead-*.apk.sha256` there. You can also [verify the signing certificate](release.md#verify-a-downloaded-apk).

Transfer the APK to the phone and tap it. If Android asks, allow the file manager to install apps. You can turn that permission off afterwards. Open **Voltstead**. If Android reports a conflict with an older installation, **keep the installed app** until you have read [the update notes](release.md#updating-an-installed-phone).

To try an unreleased change, download `voltstead-debug` from a successful [Actions run](https://github.com/Abdulali97/power-monitor/actions/workflows/android.yml?query=branch%3Amain) and extract `app-debug.apk`. It installs separately as **Voltstead Dev**, with its own storage, USB permissions and HTTPS identity.

1. With no UPS connected, look for the **Simulation** badge. The values will change every few seconds. No USB permission is needed.
2. In **Settings → Alerts & power**, enable outage and warning alerts. On Android 13 or later, allow notifications when prompted. Check the notification channel if the phone stays quiet.
3. Under **Monitoring**, swipe the scenario row and tap **Restoration**. Go back to Overview. The UPS runs on battery for ten seconds, then returns to mains. Look in **History → Simulation** for the two events. Choose **Mains** to reset the scenario.
4. Try **Replay** to compare real recorded battery and mains replies. It switches every 30 seconds. The source badge and separate histories make it easy to tell the sample data apart from real USB readings.

## Connect the UPS

Use a USB data cable and an OTG adapter that lets the phone act as the USB host. Some charging cables have no data lines. Enable OTG in Android settings if your phone has that switch. Close any other app or Termux process reading the device.

Connect **one** [supported UPS](hardware.md), tap **Connect USB** and allow access. Check for **USB** and a recent update time. Compare the readings with the UPS front panel. The app checks both protocol and model. If it cannot verify the device it will keep trying and mark any previous values stale.

A USB host can drain the phone. Check that your phone and adapter support charging while hosting before leaving them unattended. On Xiaomi devices, test with the screen locked. If readings stop, review battery restrictions for Voltstead. The optional **Keep CPU awake for USB** setting increases power use. Test it only if you see gaps.

## Open the dashboard from another device

1. Put both devices on the same private network. A computer on Ethernet can work if it can reach Wi-Fi clients.
2. On the phone, go to **Settings → Local dashboard → Private Wi-Fi** and turn on **Enable HTTPS gateway**. The phone checks the page before showing its address.
3. Scan the QR code or copy the **entire** link. For example, `https://192.168.1.12:9443` includes the scheme and port. Use the actual address shown on your phone. **Open dashboard** opens the same link locally.
4. The phone creates a self-signed certificate. Compare the full SHA-256 fingerprint from your browser’s certificate viewer with the one in Settings. A warning is expected. Stop if they differ. If your browser hides the fingerprint, use the [pinned CLI](api.md#ubuntu-client) or verify the connection through a paired [ADB tunnel](ubuntu.md).
5. Enter the current viewer code and select **Pair securely**. The code works once and expires in five minutes. The QR code contains only the URL. A browser tab keeps the session in memory for up to eight hours. A reload needs a new code.

Use **Sign out** before closing a tab. **Revoke all sessions** on the phone disconnects every browser and CLI. Changing source, changing the listener address or stopping monitoring also ends current sessions. Turn off the HTTPS gateway when you only need the phone.

## Read the chart

Open **History**, select the source you want and then the time range. Try **Grid** to look for an input drop and **Output** to check what the load saw. **Battery** shows how the bank voltage moved during the same period. Check the timestamps. A gap means the monitor missed readings, so the exact time of an outage can be uncertain.

A dash means the reading is unavailable. An input of 0 V during a transfer to battery can be real. The UPS can also report a misleading zero load. A reported charge percentage or remaining time is never a safe deadline for shutting down equipment.

The default retention is 30 days. Shortening it removes older live data during cleanup. **Transfer history** exports the entire selected source on Android. The browser exports the newest 2,000 readings for the selected range. [Importing an earlier Termux history](ubuntu.md#data-transfer) keeps that data separate.

## If something goes wrong

| What you see | What to check first |
| --- | --- |
| Empty page or `ERR_EMPTY_RESPONSE` | Copy the HTTPS address again. Typing a bare IP can send plain HTTP to the TLS port. |
| Opens on the phone only | ADB only binds to `127.0.0.1`. For direct connections select Private Wi-Fi. Guest networks, isolation between clients and VPNs can block traffic. |
| Waiting for private Wi-Fi | Connect the phone to a trusted network with a private IPv4 address. An internet connection is optional. |
| Port in use | Stop another copy of the app or choose **Change HTTPS port**. Use the updated URL on every client. |
| Invalid origin or host | Open the exact IP and port shown in the app in a new tab. Avoid aliases, embedded frames and proxies. |
| Certificate changed | Stop pairing. Check which phone and installation are serving the page. Compare the new fingerprint in person before proceeding. |
| Pairing fails | Check the code and role. Wait a minute after repeated attempts. For a full session list, sign out another client or revoke sessions on the phone. |
| USB permission or stale data | Reconnect the data cable, check OTG and tap Connect USB again. Verify only one app has claimed the UPS. Check the last update time. |
| Missing history | Check the selected source, time range, phone storage, clock and battery restrictions. A Termux import appears under **Termux → All**. |

To end monitoring, use **Stop monitoring** in Settings or **Stop** on the persistent notification. Reopen the app manually after a reboot or force stop. If a problem persists, [report it](https://github.com/Abdulali97/power-monitor/issues/new/choose) without codes, keys or private readings.
