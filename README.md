# Simple Notepad Continued

Simple Notepad Continued is a notes and checklist app for Android 15 and later.
It has all the important functions of the old app *Simple Notepad* (`org.mightyfrog.android.simplenotepad`),
which is not on Google Play now. It uses Kotlin, Jetpack Compose and Material 3, with a pure black night theme.

The app has no advertisements, no accounts and **no Internet permission**.

> [!NOTE]
> This app is independent. The developer of the old app did not make it and did not approve it.
> All the code and icons are new.

## Contents

- [Features](#features)
- [Move your notes from the old app](#move-your-notes-from-the-old-app)
- [Requirements](#requirements)
- [Build the app](#build-the-app)
- [Test the app](#test-the-app)
- [How the code is organized](#how-the-code-is-organized)
- [Release to Google Play and GitHub](#release-to-google-play-and-github)
- [Checks on a real phone](#checks-on-a-real-phone)
- [License](#license)

## Features

**Notes and checklists**

- The app saves the text automatically. Undo and redo are available.
- Checklists have drag to reorder, priority colors, strikethrough, sort, filter and a progress badge.
  You can move an item to a different checklist.
- You can change a note to a checklist, and a checklist to a note.
- You can add pictures, voice input, frequent texts, and the date and time.
- Find and replace, word and character counts, and the last 10 versions of each note.
- Read-only mode, with links for web, email, phone and (if the phone can find them) addresses.

**Order**

- Colors, folders, pin to top, archive, and a trash that keeps notes for 30 days.
- Search in all text, also without accents: `cafe` finds `Café`.
- Swipe to archive or delete, with Undo.

**Home screen**

- Three widgets: one note or checklist, a list of notes or a folder, and buttons for a new note.
  In the widget of a checklist, you can tick items, and add an item with a reminder. The widget also shows the next reminder of each item.
- Shortcuts to notes and folders, and a Quick Settings tile.

**Reminders**

- Reminders for a full note, and for each item of a checklist.
- Preset times, a custom time, and repeat each day, week, month or year. A weekly reminder can use more than one day.
- An item with a repeating reminder loses its tick at the next alarm. Thus the same list is good for routines.
- Snooze and Done in the notification. Done ticks the item. Notes can stay in the status bar. You can add a note to your calendar.

**Privacy**

- Lock a note or the full app with the fingerprint, face or PIN of the phone.
  The lock hides the text. It does not encrypt it separately.

**Data**

- Daily backup to a folder that you select. The app examines each backup and keeps the last 7. If many notes are lost, it also keeps the last good backup.
- Restore, import of `.txt` files, export to `.txt` files, share, and print (or save as PDF).

**Appearance**

- Day and night themes, pure black, wallpaper colors, accent colors, your own font, text size,
  ruled lines and a background picture.

These functions of the old app are different here:

| Old app | This app |
| --- | --- |
| Google Cloud Print | The print window of Android. Google stopped Cloud Print. |
| Dropbox add-on | The daily backup can use the folder of a cloud app. |
| Web clipping with a screenshot | Share a page to the app. It saves the title and the address. |
| Draw a "V" for voice input | Insert → Voice input |

## Move your notes from the old app

> [!CAUTION]
> Do not remove the old app and do not reset the old phone before you complete these steps.

1. In the old app, export the notes to `.txt` files.
2. Copy the files to the new phone.
3. In this app, open **Settings → Backup, import and export → Select a folder**.
4. If the example text shows incorrect characters, select a different text encoding.
5. Select **Import**. If you import the same files again, the app does not add them again.

The old export files contain only text. They do not contain colors, folders or reminders.

## Requirements

| Item | Version | Where the project sets it |
| --- | --- | --- |
| JDK | 21 | `jvmToolchain(21)` in [`app/build.gradle.kts`](app/build.gradle.kts) |
| Android SDK platform | API level 37.1 (`compileSdk`) | [`app/build.gradle.kts`](app/build.gradle.kts) |
| Gradle | 9.9.2 (the wrapper downloads it) | [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties) |
| Phone or tablet | Android 15 (API level 35) or later | `minSdk = 35` in [`app/build.gradle.kts`](app/build.gradle.kts) |

Set `JAVA_HOME` to the JDK folder and `ANDROID_HOME` to the SDK folder.

## Build the app

Run all commands from the repository root.

```bash
./gradlew :app:assembleDebug     # debug APK → app/build/outputs/apk/debug/
./gradlew :app:assembleRelease   # small release APK → app/build/outputs/apk/release/
./gradlew :app:installDebug      # build, then install on the connected phone
```

Without an upload key, `assembleRelease` signs the APK with the debug key, and `bundleRelease` stops with an error.

## Test the app

All tests run on the JVM. They do not need a phone. Before you push, run the same checks as CI:

```bash
./gradlew assembleDebug test verifyRoborazziDebug lintDebug
```

The screenshot tests compare the real screens with the pictures in
[`app/src/test/screenshots/`](app/src/test/screenshots/). After a planned change of the UI, do these steps:

1. Run `./gradlew :app:recordRoborazziDebug`.
2. Look at each new picture.
3. Commit the pictures with the change.

This command makes the images for the Play listing in `app/build/play-listing/`:

```bash
./gradlew :app:testDebugUnitTest -Pscreenshots
```

## How the code is organized

The code is in `app/src/main/java/com/wolfcola/simplenotepadcontinued/`.

| Folder | Contents |
| --- | --- |
| `data/` | The Room database, the settings file and `NotesRepository` |
| `text/` | Search, undo, links and counts |
| `transfer/` | Backup, restore, `.txt` import and export, print |
| `reminder/` | Alarm times, alarms and notifications |
| `system/` | Note lock, shortcuts, tile, daily work |
| `widget/` | Home screen widgets (Glance) |
| `ui/` | All screens (Compose) |

`AppContainer` in [`NotepadApp.kt`](app/src/main/java/com/wolfcola/simplenotepadcontinued/NotepadApp.kt) makes one object of each type.

After a change of the database, increase the version in `NotesDatabase`, write a migration and add a test.
The schema of each version is in `app/schemas/`.

## Release to Google Play and GitHub

A tag such as `v1.2.3` starts the release in [CI](.github/workflows/android.yml).
CI builds a signed APK and a signed AAB, and attaches them to a GitHub Release.

### Set up the upload key (one time)

1. Keep the upload key outside of the repository, for example in `~/keystores/`. Keep a copy in a password manager.
2. For local builds, create `keystore.properties` in the repository root. Git ignores this file.
   ```properties
   storeFile=/path/to/simplenotepad-upload.jks
   storePassword=…
   keyAlias=upload
   keyPassword=…
   ```
3. For CI, set the repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.
   Make the first one with `base64 -w0 simplenotepad-upload.jks | gh secret set KEYSTORE_BASE64`.

> [!IMPORTANT]
> Google makes and keeps the key that signs the Play version. The key here is only the upload key for Play.
> It also signs the APK on GitHub. Thus the two versions have different signatures and cannot update each other.
> To change from one to the other: make a backup, uninstall the app, install the other version, and restore the backup.

### Make a release

1. Make sure that CI passes on `main`.
2. Select a version that is higher than the last one. `versionCode` is `MAJOR × 1,000,000 + MINOR × 1,000 + PATCH`.
3. Push the tag:
   ```bash
   git tag -a v1.0.0 -m "Release 1.0.0"
   git push origin v1.0.0
   ```
4. Download the AAB from the GitHub Release and upload it in Play Console.

For the first release, Play Console also needs these items: the address of the
[privacy policy](privacy_policy.md), the data safety form (no data collected or shared), the content rating,
and the listing images. A new personal developer account must first run a closed test
with a minimum of 12 testers for 14 days.

## Checks on a real phone

The automatic tests cannot examine these items. Do them before a release.

- [ ] Put each widget on the home screen. Tick a checkbox in the note widget. Change the size, color and opacity.
- [ ] Touch "Add item" in the widget of a checklist. The keyboard must not hide the text or the "Add" button. Add an item with a reminder for a time that is 2 minutes later. Make sure that the widget shows it and that it rings.
- [ ] Set a reminder for 2 minutes later. Turn the screen off. Make sure that it rings.
- [ ] Set a reminder, then restart the phone. Make sure that the reminder rings.
- [ ] Do the same two checks with the reminder of a checklist item. Touch "Done" in the notification. Make sure that the item has a tick.
- [ ] Install the new version on a phone that has the last version and notes. Make sure that all notes and reminders are there.
- [ ] Lock a note. Close the app, wait 30 seconds, then open the note with the fingerprint and with the PIN.
- [ ] Look at the recent apps while a locked note is open. The text must not show.
- [ ] Write a note while you turn the phone. Then stop the app from the recent apps, and look at the note again.
- [ ] Use voice input, the camera and the gallery.
- [ ] Write quickly with the keyboard of the phone (on a Samsung phone: Samsung Keyboard). The cursor must not jump.
- [ ] Use the note list and a checklist with TalkBack.
- [ ] Make a backup in a folder, remove the app, install it again, and restore the backup.
- [ ] Print a note, and save it as a PDF.

## License

The code has the [MIT license](LICENSE). The icons are
[Material Symbols](https://fonts.google.com/icons) from Google, with the Apache 2.0 license.
