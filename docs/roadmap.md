# Where Voltstead could go next

These are proposals. The [README](../README.md) lists what works today. If one of these would make a difference in your setup, [tell us how](https://github.com/Abdulali97/power-monitor/issues/new/choose).

## Use a Raspberry Pi or home server instead of a phone

A spare phone is handy because it has a screen, Wi-Fi and its own battery. People with an always-on Linux box may prefer to run the monitor there. The [desktop simulator](build.md#try-it-without-a-phone) already runs the worker, SQLite adapter and HTTPS dashboard on a JVM. Today it reads simulated or captured data only.

A good first target would be a Raspberry Pi running Linux, with the same FARBER USB cable and the same browser interface.

1. Implement a Linux USB transport behind [`Transport`](../core/src/main/kotlin/power/Transport.kt). Check device identity and exclusive access. Use narrow device permissions so the service can run without root.
2. Exercise cable disconnects, timeouts and reboots with captured replies and then the physical unit. Keep one polling worker. If another UPS service already owns the USB interface, report that clearly.
3. Provide durable storage, retention and schema upgrades. Give the owner a local way to check the certificate, approve clients and revoke them without a phone.
4. Package the service for a normal Linux installation first. Assess NAS and container support once USB permissions, key storage and service restarts are predictable.

A first milestone would be a chart that survives a reboot and a browser session that can be revoked from the host. The simulator’s fixed development password and developer flag must stay out of a deployed service.

## Support more UPS models

A matching `0665:5161` identifier alone tells us very little. A useful compatibility report includes the model printed on the case, firmware, USB IDs, protocol if known, and whether a measurement agrees with the front panel. A redacted record of a normal mains reading is a good start. No live fault or outage experiment is needed.

New profiles need explicit identification, a reviewed set of information queries, field-by-field tests and a clear explanation of unsupported readings. The [existing hardware notes](hardware.md) show the level of evidence available for the first profile.

## Other useful contributions

- **Outage reports.** Distinguish a complete outage from a gap in monitoring and show daily totals with that uncertainty visible.
- **Home Assistant.** Start with a read-only sensor integration using the local API. Explore revocable per-client credentials before promising unattended access.
- **History portability.** Restore an exported Voltstead backup on a new phone with duplicate detection and a preview before import. Today CSV and JSON are for analysis.
- **Accessibility and translation.** Test with TalkBack and large text, add chart summaries and move interface copy into translation resources.

When suggesting something new, describe the decision you are trying to make. “I need to know whether the fridge stayed powered while I was away” gives a contributor more to work with than “add more charts.”
