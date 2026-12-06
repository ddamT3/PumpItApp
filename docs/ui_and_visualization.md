# UI and Visualization

Dashboard components:

- CGM chart
- Basal chart
- IOB chart
- Bolus markers
- Device events
- User mode timeline

User modes:
- Normal
- Sleep
- Exercise
- Eating Soon

## Data Origin Status

The page title is left-aligned and a small, regular-weight status is aligned
to the right:

- green `Data Updated`: successful online request for the current window;
- red `Data Cached`: locally cached data is being displayed;
- orange `Historical`: temporary historical request.

Calendar availability dots use the same color as the active chart dataset.
Pump and Sensor Set retain their source timestamp inside the Data source card.

## Sensor Set Calendar Control

The Sensor Set page includes a `Sync with Android calendar` switch. Status
text reports permission requirements, pending synchronization, successful
synchronization, or removal of managed events. Enabling the switch is
persistent but creates or refreshes events only after the next successful
current-data update. Disabling it removes events created by PumpItApp.

## Bottom Navigation

Dashboard, Calendar, Pump, Sensor Set, and Login are presented in a Material 3
`NavigationBar`. The navigation content is 64 dp high; system navigation insets are added separately rather than included in that fixed content height. The implementation does not enable edge-to-edge mode explicitly.

## Login and advanced diagnostics

Login displays the application logo centered above the compact authentication card. The redundant Login heading inside the card is removed. Vertical scrolling remains available when the content exceeds the viewport.

Login provides sign-in, application Exit, version information (REV), update controls and Advanced debug. Monitor is accessible through Advanced debug rather than the bottom navigation bar. Monitor Exit returns to Login. The optional automatic release check is distinct from downloading and installing an APK; installation requires user action.

## Sensor Set warnings

The displayed estimated sensor session end and set-change reminder dates are red and bold when due today or overdue. Remaining insulin is red and bold at or below 20 U. These visual indicators do not change the calculation or represent treatment recommendations.

## Navigation status and diagnostics

The bottom navigation uses small status dots: Login green after successful authentication and red after authentication failure; Dashboard green when Data Updated (not while loading); Sensor Set red when an existing warning is active (insulin remaining at most 20 U, sensor session end or infusion set reminder due today or earlier). These dots are informational, not medical alarms. No additional network requests are made for them. The current-cache ZIP export is located in Login > Advanced debug and requires an authenticated account matching the committed cache. Keep exported health data private. Dashboard spacing separates date and time labels and gives the basal lane more vertical space.

Android system Back requests application Exit from every screen, using the same guarded exit path as Login Exit. Active operations block exit; the user can retry after completion. The Advanced debug screen's own Exit button still returns to Login. Android dialogs and the keyboard retain normal Back handling.

Login provides side-by-side User Guide and Report Issue buttons above Advanced debug. Guides open the public Markdown files in the browser with Italian/English selection. Report Issue shows a public-data warning before opening the GitHub issue chooser. No account data, diagnostics or automatic submissions are attached.

Horizontal timeline dragging translates the recorded time-dependent graphics layer while the scales, lane backgrounds and center cursor remain stationary. The upper snapshot and committed time window are unchanged during the gesture; newly exposed areas contain no data. Release commits the accumulated displacement once, using the plot width; cancellation restores the original position. No additional downloads, bitmap snapshots or side pre-rendering are used.

The Login title uses the approved PumpItApp wordmark; the Android launcher uses the approved pump-and-chart icon without a heart. No D20 emblem is included.
