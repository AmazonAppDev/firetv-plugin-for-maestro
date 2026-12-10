# Maestro with the Amazon Fire TV plugin: test report

What was verified for Maestro with the Amazon Fire TV plugin, on which device types, and the known issues with
their workarounds.

| Item | Details |
|---|---|
| **Build** | Maestro 2.4.0 + maestro-firetv-plugins 1.0.0, the pre-release build tested for `tv-2.4.0` |
| **Host** | macOS 26 on Apple silicon, JDK 17, Node.js 20 |

## Summary

- **All 39 Vega TV commands and every Fire TV plugin command** were run on real devices and the Vega Virtual Device,
  plus all 17 portable remote keys and the README's "Not portable" claims for Vega.
- **Vega TV (physical):** 28 of 30 command rows pass, 2 work in part (`findAndExecuteRemoteMoves`, `optional: true`
  on plugin commands), none fail.
- **Fire TV (Fire OS 8):** 27 of 31 command rows pass, 2 work in part (*paused* audio, `optional: true`), and the touch
  commands (2 rows: `tapOn`, `doubleTapOn`, `longPressOn`) do nothing on a TV.
- **7 known issues** (see [Known issues](#known-issues)): 5 have a workaround that was verified, KI-5 needs none today,
  and KI-7 has none. None blocks writing and running flows with `navigateTo`, `pressKey` and the assertions.

## Devices

| Device type | Details | Connection |
|---|---|---|
| **Vega TV (physical)** | Vega OS 2.x, armv7. Locked, non-root device with developer mode on (as a 3P developer has it) | USB, and a remote device connection |
| **Vega Virtual Device (VVD)** | Vega OS 2.0, aarch64, on the Mac | local |
| **Fire TV (Fire OS 8)** | Fire OS 8.0 (Android 11), armeabi-v7a, not rooted | USB |

### Apps tested

| Platform | App | Type | Used for |
|---|---|---|---|
| Vega TV, VVD | Kepler Video App (`com.amazondeveloper.keplervideoapp`) | React Native sample | Home rows, detail page, player: D-pad keys, `navigateOnList`, `tapOn` / `doubleTapOn` / `longPressOn`, assertions, playback state, files, shell, clipboard, `rebootDevice` |
| Vega TV, VVD | Vega Sports App (`com.amazondeveloper.keplersportapp`) | React Native sample | Login screen: `navigateTo` to buttons and inputs, `optional: true`, the "Not portable" checks, `switchTo` |
| Vega TV, VVD | SampleNativeApp (`com.amazondeveloper.sample`) | Native C++ sample | `openLink` with a query, `clearLogs` / `assertLogs` |
| Vega TV, VVD | VTube (`com.amazondeveloper.kepler.react.vtube`) | React Native app with a WebView screen | `findAndExecuteRemoteMoves`, `navigateTo` on its React Native home screen |
| VVD | Hello World (`com.amazondeveloper.helloworld`) | React Native template (`vega project generate`) | `findAndExecuteRemoteMoves` on the template's tiles |
| Fire TV | Launcher (`com.amazon.tv.launcher`) and Settings | Built-in | `navigateTo`, `navigateOnList`, keys, assertions, `tapOn`, `switchTo`, `rebootDevice` |
| Fire TV | Amazon Music (`com.amazon.bueller.music`) | Built-in | `launchApp`, `stopApp`, `killApp`, `assertActivity` |
| Fire TV | Silk browser (`com.amazon.cloud9`) | Built-in | `openLink`, `configureWebContent`, `assertAudioPlaybackState` (MP3) |
| Fire TV | PBS KIDS Video (`org.pbskids.video`) | Free app from the Appstore | `assertVideoPlaybackState` |

Each flow ran at least once per device; the core flows ran 2 to 3 times.

## Results by command

✅ works as documented · ⚠️ works in some cases (see the note and the known issue) · ❌ does not work · — not available on
that platform

| Area | Command | Vega TV | VVD | Fire TV | Notes |
|---|---|---|---|---|---|
| App lifecycle | `launchApp` | ✅ | ✅ | ✅ | |
| App lifecycle | `stopApp` | ✅ | ✅ | ✅ | |
| App lifecycle | `killApp` | ✅ | ✅ | ✅ | |
| App lifecycle | `openLink` | ✅ | ✅ | ✅ | Vega: deep link with a query reaches the app. Fire TV: a web link opens Silk |
| App lifecycle | `assertAppInstalled` | ✅ | ✅ | ✅ | |
| Input | `pressKey` (portable keys), `back` | ✅ | ✅ | ✅ | All 17 portable keys; the effect was checked for the D-pad, CENTER, ENTER, BACK, HOME and PLAY_PAUSE |
| Input | `pressKey: POWER` | ✅ | ✅ | ✅ | Sent and the session recovers. The Fire TV model tested does not sleep on POWER (also not with `adb shell input keyevent 26`) |
| Input | `tapOn` | ✅ | ✅ | ❌ | Vega: focus + CENTER. Fire TV: reports success and does nothing ([KI-4](#ki-4-fire-tv-tapon-doubletapon-and-longpresson-do-nothing)) |
| Input | `doubleTapOn`, `longPressOn` | ✅ | ✅ | ❌ | Same as `tapOn` |
| Navigation | `navigateTo` | ✅ | ✅ | ✅ | React Native and native screens |
| Navigation | `navigateOnList` | ✅ | ✅ | ✅ | |
| Navigation | `findAndExecuteRemoteMoves` | ⚠️ | ⚠️ | ✅ | Deprecated; use `navigateTo`. Fails for focus-only elements and enlarged tiles, and always reports success ([KI-2](#ki-2-findandexecuteremotemoves-cant-reach-elements-that-are-only-focusable), [KI-3](#ki-3-findandexecuteremotemoves-computes-wrong-moves-and-always-reports-success)) |
| Assertions | `assertVisible`, `assertNotVisible` | ✅ | ✅ | ✅ | Text, id, regex and `focused` selectors |
| Assertions | `assertTrue` | ✅ | ✅ | ✅ | |
| Assertions | `assertActivity` | ✅ | ✅ | ✅ | Vega: component id. Fire TV: activity class |
| Assertions | `assertLogs`, `clearLogs` | ✅ | ✅ | ✅ | Vega: the first log lines of a freshly started app may be missing; assert on later events |
| Flow control | `extendedWaitUntil`, `waitForAnimationToEnd` | ✅ | ✅ | ✅ | |
| Flow control | `repeat`, `retry`, `runFlow` (+ `when`) | ✅ | ✅ | ✅ | |
| Flow control | `runScript`, `evalScript` | ✅ | ✅ | ✅ | |
| Files and shell | `takeScreenshot` | ✅ | ✅ | ✅ | |
| Files and shell | `pushFile`, `pullFile` | ✅ | ✅ | ✅ | Vega: `/tmp`. Fire TV: `/sdcard` |
| Files and shell | `runShellCommand` | ✅ | ✅ | ✅ | Output read back as a variable |
| Files and shell | `setClipboard`, `copyTextFrom` | ✅ | ✅ | ✅ | |
| Device | `getOsVersion`, `getLocale` | ✅ | ✅ | ✅ | |
| Device | `rebootDevice` | ✅ | ✅ | ✅ | Passes on a physical Vega TV (confirmed in another team's setup), the VVD and Fire TV. Fire TV: the host's adb server had to be restarted once after the reboot to see the device again |
| Device | `waitForDeviceUptime`, `recoverDevice` | ✅ | ✅ | ✅ | |
| Playback | `assertVideoPlaybackState` | ✅ | ✅ | ✅ | playing, paused, stopped. Use `duration` for short checks (default 60 s for playing) |
| Playback | `assertAudioPlaybackState` | ✅ | ✅ | ⚠️ | Fire TV: *paused* is reported as *stopped* ([KI-6](#ki-6-fire-tv-assertaudioplaybackstate-never-detects-paused)) |
| Multi-device | `switchTo` | ✅ | ✅ | ✅ | Vega to Vega, and Fire TV to Vega and back, in one flow |
| Fire TV web | `configureWebContent` | — | — | ✅ | Fire OS only: pages in the Silk browser |
| Framework | `optional: true` | ⚠️ | ⚠️ | ⚠️ | Works on core commands and some plugin commands; several plugin commands abort the flow ([KI-1](#ki-1-optional-true-is-ignored-by-several-plugin-commands)) |

### `optional: true` by command

A failed step with `optional: true` should be marked WARNED and the flow should continue.

| Command | Device | Result |
|---|---|---|
| `extendedWaitUntil` (core) | Fire TV, VVD | ✅ WARNED, flow continues |
| `assertActivity` (plugin) | Vega TV, VVD | ✅ WARNED, flow continues |
| `navigateTo` (plugin) | Fire TV | ✅ WARNED, flow continues |
| `navigateTo` (plugin) | Vega TV, VVD | ❌ **Aborts** with a stack trace |
| `findAndExecuteRemoteMoves` (plugin) | Vega TV, VVD | ❌ **Aborts** |
| `navigateOnList`, `pushFile` (plugin) | Fire TV, VVD | ❌ **Aborts** |
| `switchTo` (core, device not connected) | VVD | ❌ **Aborts** |

### Not portable between Vega TV and Fire TV (Vega side)

The README's "Not portable" claims for Vega TV were checked on a physical Vega TV and the VVD; all hold.

| Command | On Vega TV |
|---|---|
| `swipe`, `scroll`, `scrollUntilVisible` | Throw: "not applicable on D-pad TV" (use `pressKey` / `navigateOnList`) |
| `setLocation`, `travel` | Throw: "setLocation not applicable for TV devices" |
| `startRecording` | Throws: "not available in Automation Toolkit API" |
| `pressKey` with the 13 unmapped keys (VOLUME_UP/DOWN, LOCK, ESCAPE, TAB, REMOTE_BUTTON_A/B, TV_INPUT, TV_INPUT_HDMI_1/2/3, REMOTE_SYSTEM_NAVIGATION_UP/DOWN) | Throws: "Key &lt;KEY&gt; is not mapped for Vega" |
| `clearState`, `setPermissions`, `launchApp` with `clearState` / `permissions` / `arguments` | Report success and do nothing, as the README warns: set these up outside the flow |

These errors are plain Java exceptions with a stack trace, so `optional: true` does not turn them into warnings
either (see KI-1).

## Known issues

| ID | Issue | Platform | Severity | Workaround | Status |
|---|---|---|---|---|---|
| KI-1 | `optional: true` ignored by several plugin commands; the flow aborts with a stack trace | Vega TV, Fire TV | Major | ✅ `runFlow` + `when` | Fixed in `tv-2.4.0`; re-test on the release candidate |
| KI-2 | `findAndExecuteRemoteMoves` can't reach elements that are only focusable | Vega TV | Minor | ✅ `navigateTo` | Open |
| KI-3 | `findAndExecuteRemoteMoves` computes wrong moves and always reports success | Vega TV | Minor | ✅ `navigateTo` | Open |
| KI-4 | Fire TV: `tapOn`, `doubleTapOn`, `longPressOn` report success but do nothing | Fire TV | Major | ✅ `navigateTo` + `pressKey` | Fixed in `tv-2.4.0` |
| KI-5 | Keys are sent as numeric key codes that can change between OS updates | Vega TV | Minor | none needed today | Open |
| KI-6 | Fire TV: `assertAudioPlaybackState` never detects *paused* | Fire TV | Minor | ✅ read `dumpsys media_session` | Open |
| KI-7 | `switchTo` to a device that isn't connected ignores `optional: true` | Vega TV, Fire TV | Minor | ❌ none | Open |
| KI-8 | Fire TV: `launchApp` fails for apps that have only a TV launcher entry | Fire TV | Major | ✅ `arguments: activity:` | Open |

### KI-1: `optional: true` is ignored by several plugin commands
**What happens:** a failing `navigateTo` (Vega), `findAndExecuteRemoteMoves`, `navigateOnList` or `pushFile` with
`optional: true` aborts the flow with a Java stack trace instead of being WARNED.
**Cause:** Maestro turns a failure into a warning only for a Maestro error; these plugin commands throw a plain
`RuntimeException`. `assertActivity`, and `navigateTo` on Fire TV for a missing target, throw a Maestro error and work.
**Workaround (verified):** don't rely on `optional` for these commands; branch with `runFlow` + `when: visible:` instead.
**Fix (in `tv-2.4.0`):** plugin commands report their errors as Maestro errors, so `optional: true` turns a failure
into a warning and the flow continues. To be re-tested on the release candidate.

### KI-2: `findAndExecuteRemoteMoves` can't reach elements that are only focusable
**What happens:** on Vega, the command can't see elements that are marked `focusable` but not `clickable`: text inputs,
and every tile of the Hello World React Native template app ("Source null is not found or no tile focused on the
grid").
**Cause:** on Vega the command builds its grid from clickable elements only. Vega also marks containers focusable, such
as a rail of tiles or a WebView host, and counting them sends the wrong keys.
**Workaround (verified for text inputs; not tried on the Hello World tiles):** use `navigateTo`.
**Changed in `tv-2.4.0`:** the Vega parser keeps `focusable`, so plugin checks for focusable elements match on Vega. The
grid of this command is unchanged.

### KI-3: `findAndExecuteRemoteMoves` computes wrong moves and always reports success
**What happens:** when the focused tile is enlarged (common on TV home screens), or two elements sit a few pixels apart
vertically, the command puts them in different rows and sends wrong keys. A destination given as an `id` isn't found
when the element also has a label. The command reports success in every case.
**Cause:** rows are bucketed by screen position in 10-pixel bands, an element's key is its text or label before its
id, and arrival isn't checked.
**Workaround (verified):** use `navigateTo`; if you use this command, follow it with `assertVisible: {..., focused: true}`.

### KI-4: Fire TV: `tapOn`, `doubleTapOn` and `longPressOn` do nothing
**What happens:** on a Fire TV the commands report success, but the target doesn't open.
**Cause:** they inject touch events, and a TV has no touch input (a raw `adb shell input tap` is ignored too). Vega
falls back to focus + CENTER; Fire TV has no such fallback.
**Workaround (verified):** `navigateTo` to the item, then `pressKey: Remote Dpad Center` (or `andSelect: true`).
**Fix (in `tv-2.4.0`):** on a device without a touchscreen, `FireOSDriver` moves focus to the element at the tap
point with the D-pad and presses CENTER (a long CENTER press for `longPressOn`), as Vega does. Verified on a Fire TV
Stick 4K Max (Fire OS 8.0, not rooted): `tapOn` on Settings tiles across rows, on a nav bar tab and on rows of a list
that scrolls under the focus; `longPressOn` on a list row; `doubleTapOn` on a nav bar tab. A target with no label that
is unique on screen (launcher tiles) is followed by position only, so when its row scrolls the command fails with a
Maestro error rather than select a neighbour: use `navigateTo` there.

### KI-5: keys are sent as numeric key codes
**What happens:** every key press works today, but goes out as `inputd-cli button_press <number>`, and `inputd-cli`
warns that the numbers can change between OS updates.
**Workaround:** none needed: keys work today. Re-check key input after a Vega OS update.

### KI-6: Fire TV: `assertAudioPlaybackState` never detects *paused*
**What happens:** after pausing an app such as Silk, its media session is PAUSED, but the command reports PLAYING
for about 9 s and then STOPPED, so `state: paused` fails (and a `state: playing` check right after a pause can pass
wrongly). Apps whose audio player itself pauses (PBS KIDS Video) are detected correctly.
**Cause:** on Fire OS the audio check reads only the app's player in `dumpsys audio`, never the media session; Silk's
AAudio stream stays *started* after the pause, then stops. The video check uses the media session and isn't affected.
**Workaround (verified):** assert `playing` only, or read `dumpsys media_session` with `runShellCommand`
(state=2 is paused).

### KI-7: `switchTo` to a device that isn't connected ignores `optional: true`
**What happens:** the flow aborts ("Device with id … is not connected") instead of WARNED. Without `optional`, the
error is clear and expected.
**Workaround:** none in Maestro. Check that the device is connected before the run.

### KI-8: Fire TV: `launchApp` fails for apps that have only a TV launcher entry
**What happens:** on Fire OS, `launchApp` reports `Unable to launch app <appId>` for an installed app whose manifest
declares only the `LEANBACK_LAUNCHER` category, as many streaming apps do. The on-device driver asks Android for the
app's launch intent, and Android looks only for the regular launcher categories. Apps that also declare `LAUNCHER`
launch normally.
**Workaround:** pass the app's TV launcher activity. Find it once:

```bash
adb -s <serial> shell cmd package resolve-activity --brief -a android.intent.action.MAIN \
    -c android.intent.category.LEANBACK_LAUNCHER <appId>
```

The last line of the output is `<appId>/<activity>`. Then launch it with:

```yaml
- launchApp:
    appId: <appId>
    arguments:
      activity: <activity>
```

`arguments` is ignored on Vega TV, so in a flow shared by both families put this step in a `runFlow` with
`when: platform: Android`.
