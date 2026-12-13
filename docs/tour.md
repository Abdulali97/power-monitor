# A tour of Voltstead

These are captures of the working Android interface and the bundled browser dashboard. They use generated readings, including a simulated outage. Times and values vary between runs. Select any image for the full view.

[Android app](#android-app) · [Desktop and mobile browsers](#desktop-and-mobile-browsers) · [Set up your phone](getting-started.md) · [Reproduce the screenshots](build.md#check-your-changes)

## Android app

The phone owns the USB connection. Start with the badge in the top-right corner. It tells you whether you’re looking at **USB**, **Replay** or **Simulation**. These Android 14 views were rendered with Robolectric.

| Mains power | Low battery | Bank voltage |
| --- | --- | --- |
| [![Mains power](screenshots/android-overview.png)](screenshots/android-overview.png) | [![Low battery](screenshots/android-outage.png)](screenshots/android-outage.png) | [![Bank voltage](screenshots/android-battery.png)](screenshots/android-battery.png) |

| History and events | Device profile | Read-only diagnostics |
| --- | --- | --- |
| [![History and events](screenshots/android-history.png)](screenshots/android-history.png) | [![Device profile](screenshots/android-device.png)](screenshots/android-device.png) | [![Read-only diagnostics](screenshots/android-developer.png)](screenshots/android-developer.png) |

| Monitoring and alerts | Local HTTPS sharing | Retention and export |
| --- | --- | --- |
| [![Monitoring and alerts](screenshots/android-settings.png)](screenshots/android-settings.png) | [![Local HTTPS sharing](screenshots/android-sharing.png)](screenshots/android-sharing.png) | [![Retention and export](screenshots/android-preferences.png)](screenshots/android-preferences.png) |

The example QR points to a reserved demonstration address. Use your own phone’s QR code to connect. Credentials stay off this page.

## Desktop and mobile browsers

[Pair a browser](#pair-a-browser) · [Follow the power](#follow-the-power) · [See a warning](#see-a-warning) · [Review a power cut](#review-a-power-cut) · [Check the bank](#check-the-bank) · [Inspect the hardware](#inspect-the-hardware) · [Read the API](#read-the-api) · [Run a diagnostic](#run-a-diagnostic) · [Manage access](#manage-access)

### Pair a browser

Choose Private Wi-Fi or ADB only on the phone. Open the full HTTPS address, compare the fingerprint and use the current code.

<p>
  <a href="screenshots/desktop-pair.png"><img src="screenshots/desktop-pair.png" width="73%" alt="Pair a browser in the desktop dashboard"></a>
  <a href="screenshots/mobile-pair.png"><img src="screenshots/mobile-pair.png" width="23%" alt="Pair a browser in the mobile browser"></a>
</p>

### Follow the power

The grid feeds the UPS on the left, and the equipment it powers appears on the right. Look for both a recent timestamp and the correct source. **Live** describes the stream from the phone. **Simulation** tells you where the readings came from.

<p>
  <a href="screenshots/desktop-overview.png"><img src="screenshots/desktop-overview.png" width="73%" alt="Follow the power in the desktop dashboard"></a>
  <a href="screenshots/mobile-overview.png"><img src="screenshots/mobile-overview.png" width="23%" alt="Follow the power in the mobile browser"></a>
</p>

### See a warning

This simulated bank is down to 21.8 V. Open the bell for active warnings. The battery path shows that the grid has dropped out.

<p>
  <a href="screenshots/desktop-alerts.png"><img src="screenshots/desktop-alerts.png" width="73%" alt="See a warning in the desktop dashboard"></a>
  <a href="screenshots/mobile-alerts.png"><img src="screenshots/mobile-alerts.png" width="23%" alt="See a warning in the mobile browser"></a>
</p>

### Review a power cut

The example history includes an 80-second outage. Select a measurement and range to see min, average and max. The export includes all measurements for up to 2,000 of the most recent samples.

<p>
  <a href="screenshots/desktop-history.png"><img src="screenshots/desktop-history.png" width="73%" alt="Review a power cut in the desktop dashboard"></a>
  <a href="screenshots/mobile-history.png"><img src="screenshots/mobile-history.png" width="23%" alt="Review a power cut in the mobile browser"></a>
</p>

### Check the bank

The chart shows voltage falling during the outage and rising after mains returns. This battery pack is rated at 24 V. The firmware’s estimate of minutes remaining is unreliable.

<p>
  <a href="screenshots/desktop-battery.png"><img src="screenshots/desktop-battery.png" width="73%" alt="Check the bank in the desktop dashboard"></a>
  <a href="screenshots/mobile-battery.png"><img src="screenshots/mobile-battery.png" width="23%" alt="Check the bank in the mobile browser"></a>
</p>

### Inspect the hardware

Expand a reading such as **QGS** to compare the raw reply and parsed values. Scroll down the full capture to see all 50 discovery results. Only 24 validated information requests can reach the UPS.

[Full desktop device report](screenshots/desktop-device.png) · [Full mobile device report](screenshots/mobile-device.png)

<details>
<summary>Show the complete device reports</summary>

<p>
  <a href="screenshots/desktop-device.png"><img src="screenshots/desktop-device.png" width="73%" alt="Inspect the hardware in the desktop dashboard"></a>
  <a href="screenshots/mobile-device.png"><img src="screenshots/mobile-device.png" width="23%" alt="Inspect the hardware in the mobile browser"></a>
</p>

</details>

### Read the API

Choose **status** and select **Send**. The explorer shows the response data for the current session. The [API guide](api.md) covers response envelopes, history filters and streaming.

<p>
  <a href="screenshots/desktop-api.png"><img src="screenshots/desktop-api.png" width="73%" alt="Read the API in the desktop dashboard"></a>
  <a href="screenshots/mobile-api.png"><img src="screenshots/mobile-api.png" width="23%" alt="Read the API in the mobile browser"></a>
</p>

### Run a diagnostic

After local approval, the developer console can queue a single **ups.query QGS** read. It shows the raw reply, time taken and parsed fields. For a read that never touches USB, use **fixture QGS**.

<p>
  <a href="screenshots/desktop-developer.png"><img src="screenshots/desktop-developer.png" width="73%" alt="Run a diagnostic in the desktop dashboard"></a>
  <a href="screenshots/mobile-developer.png"><img src="screenshots/mobile-developer.png" width="23%" alt="Run a diagnostic in the mobile browser"></a>
</p>

### Manage access

Check when your session ends, change the theme or sign out. Go back to the phone to change the data source, port, retention or access for everyone.

<p>
  <a href="screenshots/desktop-settings.png"><img src="screenshots/desktop-settings.png" width="73%" alt="Manage access in the desktop dashboard"></a>
  <a href="screenshots/mobile-settings.png"><img src="screenshots/mobile-settings.png" width="23%" alt="Manage access in the mobile browser"></a>
</p>
