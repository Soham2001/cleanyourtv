# Parallax

A second home screen for a debloated Android TV, built to look and move like the Apple TV (tvOS) home
screen: a wide grid of 5:3 rounded icons, a focused icon that lifts on a real shadow while its layers
slide apart into a lean and a band of light sweeps across it, a top shelf that drifts up at half speed
as you scroll, and a backdrop that takes its colour from whatever is focused.

It is a **separate app** from the reference launcher in [`../launcher`](../launcher). Nothing in that
folder is touched, both can be installed at once, and either can be made Home. This is the
"whole new launcher" case that [`../AGENTS.md`](../AGENTS.md) routes out of the core on purpose.

> **Not tested on a real TV yet.** It is written against `minSdk` 26 and builds in CI, but no one has
> run it on a television. Until someone has, treat it as a thing to try on a set you can still reach
> over ADB — not as the Home you leave your family with. See [Before you make it Home](#before-you-make-it-home).

> Not affiliated with, authorised by or endorsed by Apple. No Apple code, font or artwork is used or
> redistributed here; the look is written from scratch with the framework's own drawing and the TV's
> own app icons. "Apple TV" and "tvOS" are Apple's trademarks, used here only to say what this
> resembles.

## What it does

| | |
|---|---|
| Grid | Every app with a `LEANBACK_LAUNCHER` or `LAUNCHER` activity, alphabetical, five to a row. An app that declares both appears once, as its TV activity. |
| Icons | A TV app's banner fills the plate. Everything else gets its square icon centred on a plate tinted from the icon's own dominant colour. |
| Focus | Scale to 1.10, a 10dp lift with the system shadow, the layers leaning away from the direction focus travelled and springing back, one specular sweep, and the app's name fading in underneath. |
| Top shelf | The focused app's banner across the top, melting into the backdrop, with its name in light type. Drifts up at half the grid's speed and fades as the first row scrolls away. |
| Backdrop | A deep, desaturated wash of the focused icon's colour, crossfading as focus moves. |
| Two extra tiles | **Inputs** (the TV's own HDMI and tuner switcher) and **Settings**, at the end of the grid, each added only where the TV actually has it. Settings is there because on many sets its activity declares no launcher category, and without it a third-party Home is a trap. |
| Clock | Top right, on by default. tvOS shows none; a TV in a room usually wants one. |
| Hold OK | App info, where the TV has that screen. |

## What it deliberately does not do

- **No `INTERNET` permission.** In fact no permissions at all: the manifest declares only package
  visibility, which is not a permission. No analytics, no network, no background service, no
  accessibility service, no boot receiver.
- **No reordering or hiding from the remote.** The order is alphabetical and fixed. Anything you want
  off the grid goes in `hidden_packages` (below) — or, better, stays disabled by the debloat list.
- **No blur, no video wallpaper, no content rows.** It targets TVs with 1 GB of RAM: at rest the grid
  is rounded rectangles, and only the focused icon animates.

## Build

Needs JDK 17 and the Android SDK (platform 34, build-tools 34.0.0). From this folder:

```sh
./gradlew --no-daemon testReleaseUnitTest lintRelease assembleRelease
```

On Windows that line is `.\gradlew.bat --no-daemon testReleaseUnitTest lintRelease assembleRelease`;
every `adb` line below is the same in either shell.

The APK lands at `app/build/outputs/apk/release/app-release.apk`. It is signed with the debug key,
like the reference launcher: this is a sideload, never a published app.

The unit tests are plain JVM tests over the ordering, the focus arithmetic and the colour picking —
the parts that can be judged without a TV:

```sh
./gradlew --no-daemon testReleaseUnitTest
```

## Install

With the TV reachable over ADB (`adb connect <tv ip>:5555`, or USB):

```sh
adb install -r app/build/outputs/apk/release/app-release.apk
```

Open it once from the TV's own app list to check it draws, then make it Home:

```sh
adb shell cmd package set-home-activity io.github.soham2001.parallax/io.github.soham2001.parallax.HomeActivity
```

Reboot once and confirm it came back as Home, and that ADB still answers:

```sh
adb shell dumpsys activity activities | grep mFocusedApp
```

(In PowerShell, `| Select-String mFocusedApp` instead of `| grep`.)

### Before you make it Home

The rules in [`../PROMPT.md`](../PROMPT.md) apply to this launcher exactly as they do to the reference
one, and they are the difference between a TV you can fix and a brick:

- **Do not disable the stock launcher** until this one is installed and confirmed as Home by the
  `dumpsys` line above. If Home is gone and the stock launcher is disabled, the TV boots to nothing.
- On a **CVTE** board (any `com.cvte.*` package) leave the stock launcher enabled, and do not enable a
  remote-key helper in the same pass as the Home switch.
- **Keep ADB open** until you are sure, and close it afterwards —
  `tools/adb-closed.py <tv ip>` from the repository root is the only check that counts.
- To undo: `adb shell cmd package set-home-activity <the stock launcher's component>`, then
  `adb uninstall io.github.soham2001.parallax`.

### A firmware that only promotes a Home it knows

Some sets check the package name against an allowlist. Build under a name that firmware accepts rather
than editing the source:

```sh
./gradlew --no-daemon -PlauncherApplicationId=com.example.tv.launcher assembleRelease
```

## Settings

There is no settings screen. Four resources are the whole of it, in
`app/src/main/res/values/`:

| Resource | Default | What it does |
|---|---|---|
| `grid_columns` (`integers.xml`) | `5` | Icons per row. The 5:3 icon shape and the row height follow from this and the real screen width. |
| `show_clock` (`bools.xml`) | `true` | The time, top right. |
| `reduced_motion` (`bools.xml`) | `false` | Cuts the focus animation to a short, unsprung lift with no sweep. The TV's own "remove animations" developer setting already does this without touching the flag. |
| `hidden_packages` (`arrays.xml`) | empty | Packages the grid never shows. A hidden app is still installed and still running; the debloat list is the real tool. |

## How the look is put together

Four files carry it, and the arithmetic in each is unit-tested:

- **`Focus.java`** — the lean and the sweep as pure arithmetic. The tilt comes from the D-pad, because
  an Android TV remote has no touch surface to read: the icon arrives leaning the way focus was
  travelling and springs back flat.
- **`IconView.java`** — draws one plate. The layers move in opposite directions around a pivot in the
  middle of the stack, which is what reads as depth; the artwork is drawn larger than the plate by
  exactly the distance it can travel, so sliding it never uncovers an edge.
- **`Swatch.java`** — the one colour an icon is "about", scored by coverage *and* saturation so a flat
  grey background loses to the smaller coloured mark that identifies the app. Read from an 8×8
  rendering, so a focus change costs 64 pixels of work.
- **`BackdropView.java`** — one gradient and one animator for the whole screen; the crossfade
  interpolates the colour rather than fading two layers over each other.

## Contributing this upstream

Don't send the launcher itself to `Gathin23/cleanyourtv` as a pull request — a whole new launcher is
explicitly out of scope for that repository. The route is a row in
[`../SHOWCASE.md`](../SHOWCASE.md) pointing at wherever this ends up living, following
[`../docs/workflows/showcase.md`](../docs/workflows/showcase.md). That row wants a real TV, an Android
version and a screenshot, which is the work still outstanding here.
