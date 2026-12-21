<p align="center"><img src="docs/icon.png" width="96" alt="Quests icon: the day's quests as dots on blue, a few done, side quests magenta, a fact yellow"></p>

# Quests

**A calendar of quests for Android.** Each day holds *main* quests, *side* quests
and *facts*, laid out on a true-black screen made for OLED phones.

Quests is part of **claudio**, a suite of vibe-coded Android apps with a black
theme and a bold look inspired by [Teenage Engineering](https://teenage.engineering)
hardware. All claudio apps are open source and free.

**Private and offline.** Quests asks for no permissions at all, not even internet
access. No accounts, no cloud, no ads, no analytics. Your quests stay in a local
database on your phone, and the only way they leave it is a CSV file you export
yourself.

<p align="center">
  <img src="docs/screenshots/day.png" width="240" alt="Month grid and the day's main and side quests">
  <img src="docs/screenshots/facts.png" width="240" alt="Facts drawer open">
  <img src="docs/screenshots/editor.png" width="240" alt="Editing a quest">
</p>
<p align="center">
  <img src="docs/screenshots/cleared.png" width="240" alt="A cleared day with the green check">
  <img src="docs/screenshots/settings.png" width="240" alt="Settings: colors, date format, backup">
</p>

<p align="center"><sub>Screenshots taken with sample data.</sub></p>

## Install

Download the APK from the [latest release](../../releases/latest) and open it on
your phone (you may need to allow installs from your browser or file manager).
Android 10 or newer is required.

The release APK is signed with a debug key, so Android may show a warning, and
future versions install over it only if they are signed with the same key.

## How it works

The screen is split in two:

- **Top 2/5**: search, the month box and settings, then a Monday-first month
  grid. Swipe the grid left or right to change month. Tap the month box to type
  a month (`3/2027` or `0327`); long-press it to jump back to today.
- **Bottom 3/5**: the selected day. **Main** quests on the left, **side** quests
  on the right, and an empty lane in the middle that is always there to tap on.

Gestures:

| Gesture | What it does |
| --- | --- |
| Double-tap an empty spot | Write a new quest. Slide the card left to file it as main, right to file it as side. Back or a tap outside discards it. |
| Tap a quest | Edit it. The editor can also move it to another day. |
| Swipe a quest sideways | Turn a main quest into a side quest, or the other way round. |
| Swipe empty space in the day | Go to the previous or next day. |
| Hold a quest and release | Mark it done or not done. Done quests get a grey veil, then slide down under the open ones, on top of those already done. Opened again, a quest rises back to the last place among the open ones. New quests also go above the done ones. |
| Hold and drag | Reorder. Drop it on the bin at the bottom to delete it (you can undo). |

**Facts** are things to remember rather than things to do, like a birthday or
an appointment. They are yellow and live in a drawer at the bottom of the day:
tap or swipe its handle to open it. A red **!** on the handle means the day has a
fact you haven't checked off yet.

**Day cleared.** When every main and side quest of the day is done, a small
green check appears in the middle lane. Facts don't need to be done. On a future
day the check appears only if the day has quests and you finished them all early.

### The month grid

Under each day are two thin dashes:

- **Top**: main quests (blue) and side quests (magenta), split by how many of
  each the day has. A color turns grey only when *all* its quests are done.
- **Bottom**: facts (yellow), grey once they are all done or the day has passed.

Quests never fade just because their day is over: only marking them done does.

### Together with the claudio launcher

The claudio launcher (in the making) will show today's progress on the home
screen. For that, Quests lets apps signed with the same key read today's counts
(quests and facts, how many are done) and your quest colors. The text of your
quests is never shared, and no other app can read any of it.

### Settings

- Quest colors
- **Done quests**: sink below the open ones (on by default)
- Date format
- **Export CSV / restore CSV**: back up your quests to a file of your choice, or
  restore them from one. Restoring replaces everything in the app.

The CSV has the columns `id, date, type, position, done, title, body,
created_at, updated_at`. Columns are matched by name, so a hand-edited file with
missing or reordered columns still loads.

## Build from source

Requirements: JDK 17 or newer and the Android SDK (set `ANDROID_HOME`, or
`sdk.dir` in `local.properties`).

```bash
./gradlew :app:testDebugUnitTest     # unit tests
./gradlew :app:assembleDebug         # debug build
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`./gradlew :app:assembleRelease` makes a minified release build, signed with the
debug key so it can be sideloaded without a keystore.

## Project layout

```
app/           the Quests app: Kotlin, Jetpack Compose, Room, DataStore
core/design/   the claudio design system: theme, fonts, glyphs, components
```

`core/design` is shared by every claudio app; this repository carries its own
copy so it builds on its own.

## License

Quests is released under the [MIT License](LICENSE).

It bundles two fonts under the SIL Open Font License 1.1:
[Space Mono](https://fonts.google.com/specimen/Space+Mono) and
[Doto](https://fonts.google.com/specimen/Doto). Their license files are in
[`core/design/licenses`](core/design/licenses).

Teenage Engineering is named only as a design inspiration. claudio is not
affiliated with or endorsed by Teenage Engineering.
