# Known Limitations

- Tandem APIs are unofficial.
- Reverse-engineered mappings may evolve.
- Decoder coverage is not complete.
- OAuth behavior may change in future releases.
- Sensor start is an observed boundary, not the sensor-native activation time.
- Estimated sensor end assumes a 10-day session from the first observed CGM.
- Sensor serial number, lot, firmware, and pairing details are not exposed by
  the currently used Tandem Source reports.
- Calendar reminders require a visible writable Android calendar and calendar
  permissions granted by the user.
- Calendar event persistence is handled by the Android Calendar Provider;
  final display and notification timing also depend on the selected calendar
  account and installed calendar client.
- The application has been tested on selected Android devices, not every screen size, navigation mode or Android version.
- The current acquisition window is seven days; only the event codes required by implemented features are requested. The cache is not a complete medical archive.
- Cached and historical data may be stale. Successful tested updates do not establish completeness of all server data or absence of failures under all conditions.
- The application is not intended for treatment decisions, emergency monitoring or replacement of official device applications.
