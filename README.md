# Rehminder

A reminder app that reminds you when you can actually do something, such as when you get home, and rings your phone if it still isn't done by your deadline.

> **Status:** early development. Android works, iOS only shows the screens so far.

The app works without an account, and everything then stays on the phone. Signing in with Google is optional and syncs reminders through Supabase.

## What works

- **Fill in a sentence** to create a reminder: what, where, from when and until when
- **Deadlines that ring** over the lock screen, or only notify, with nudges that come more often as the deadline gets closer ([#3](https://github.com/valentinschabschneider/rehminder/issues/3))
- **Repeats:** daily, on weekdays you pick, monthly or yearly ([#11](https://github.com/valentinschabschneider/rehminder/issues/11)), also for birthdays ([#4](https://github.com/valentinschabschneider/rehminder/issues/4))
- **Places:** search for a store or address, use it once or save it, get reminded when you arrive or leave ([#1](https://github.com/valentinschabschneider/rehminder/issues/1)), and open the place in the phone's map app
- **Any store of a kind,** such as any BILLA or any supermarket ([#5](https://github.com/valentinschabschneider/rehminder/issues/5))
- **Leaving on time:** say when you have to be somewhere, and the app works out when to leave ([#6](https://github.com/valentinschabschneider/rehminder/issues/6))
- **Voice and free text:** say or type a sentence to fill in a reminder, when signed in ([#7](https://github.com/valentinschabschneider/rehminder/issues/7))
- **Calendar events** as reminders that follow when the event moves ([#2](https://github.com/valentinschabschneider/rehminder/issues/2))
- **Notes** with tappable links ([#9](https://github.com/valentinschabschneider/rehminder/issues/9)) and an optional daily summary ([#13](https://github.com/valentinschabschneider/rehminder/issues/13))
- **Optional sign-in with Google** to sync reminders between phones
- **English and German**, light and dark

## Planned

- Creating and managing reminders through Gemini ([#8](https://github.com/valentinschabschneider/rehminder/issues/8))
- Alarms, notifications, places and sign-in on iOS

## How reminding works

`ReminderEngine` in `shared` decides when to alert. Every change, alarm and reached place makes it check all open reminders again, so it catches up after a restart. `AndroidAlerts` sets exact alarms and shows notifications. `PlaceWatcher` lets Google Play services watch the places, which needs Google's Location Accuracy setting to be turned on. Searching for stores and addresses uses Google's Places API. Google allows keeping its coordinates for only 30 days, so `PlaceRefresher` fetches them again after 25 days, when the app opens and once a day.

## How syncing works

Signing in is optional. `Account` signs in with a Google ID token from Android's Credential Manager. Google gets only the SHA-256 hash of a random nonce, and Supabase checks the nonce itself against the token.

The phone's database stays the source of truth. Every change is saved there first and marked `needs_sync`. `Syncer` uploads marked rows, places before reminders, and then downloads the rows the server stored since the last sync (`synced_at`). If two phones change the same row, the later change wins for the whole row, here and in the server's trigger. Rows are only marked as deleted, so other phones learn about it. What a phone has already alerted about isn't synced.

It syncs a few seconds after each change, when the app opens, every hour through `SyncWorker` and once the phone is back online after a failure. Signing out uploads what is left and then removes the account's reminders from the phone.

A repeating reminder is stored with its time zone, so "every day at 7" stays at 7 local time when you travel or the clocks change. Each phone works out the next time itself.

The server blanks the content of a deleted reminder or place right away, and a daily job removes the row 90 days later. Done reminders stay. The database function `delete_account` deletes the signed-in user's account and everything stored with it.

## Project structure

| Folder | Content |
| --- | --- |
| `shared` | Screens, rules, database and translations for Android and iOS (Kotlin Multiplatform, Compose Multiplatform, Room) |
| `androidApp` | The Android app around the shared code |
| `iosApp` | The Xcode project for the iOS app around the shared code |
| `supabase` | Database migrations, access rules, the `parse-reminder` function and their tests |

## Run the app

You need JDK 17 or newer, the Android SDK, and a phone or emulator with Android 12 or newer.

```shell
./gradlew :androidApp:installDebug
```

The place search needs a Google Maps Platform API key with the Places API (New) turned on. Put it in `local.properties`, which stays out of Git:

```properties
PLACES_API_KEY=your-key
```

Without it, the app still builds and works, only the search is turned off.

Restrict the key to the Places API (New) and to the app's package name with the SHA-1 fingerprints of both signing keys.

### iOS

You need a Mac with Xcode and JDK 17 or newer. Without a JDK on the Mac, the build uses the one that comes with Android Studio or IntelliJ IDEA.

```shell
open iosApp/iosApp.xcodeproj
```

Run the `iosApp` scheme on a simulator or an iPhone. Xcode builds the shared code through Gradle first, which takes a few minutes the first time.

The iOS app shows the screens and keeps reminders in its own database. Alarms, notifications, place search, location, permissions and sign-in do nothing yet.

To run it on an iPhone, put your signing team into `iosApp/Configuration/Local.xcconfig`, which stays out of Git. A free personal team needs its own bundle ID. Once you are signed in to Xcode, `defaults read com.apple.dt.Xcode IDEProvisioningTeamByIdentifier` shows your team ID.

```properties
DEVELOPMENT_TEAM = YOUR_TEAM_ID
BUNDLE_ID = com.valentinschabschneider.rehminder.YOUR_TEAM_ID
```

### Release build to share

A release APK is signed with a separate key that never goes into Git. Its location and passwords go into `keystore.properties` next to `local.properties`:

```properties
storeFile=C:/path/to/rehminder-release.jks
storePassword=...
keyAlias=rehminder
keyPassword=...
```

```shell
./gradlew :androidApp:assembleRelease
```

The APK ends up in `androidApp/build/outputs/apk/release/`. Updates only install over an existing app when they are signed with the same key, so keep a backup of it. Without `keystore.properties`, the release build is unsigned.

Run the tests and Android lint:

```shell
./gradlew :shared:testAndroidHostTest :androidApp:lintDebug
```

## Run Supabase locally

You need Docker and Node.js 22.18 or newer. The app itself uses the hosted project.

```shell
npm install
npm run db:start
npm run db:test
npm run db:lint
npm run fn:test
```

Supabase Studio then runs at http://127.0.0.1:54323. `npm run db:reset` rebuilds the local database from the migrations, and `npm run db:stop` stops everything.

Every table in `public` needs row level security, policies and explicit grants, because new tables are not exposed through the API by default. What the API must not reach goes into the `private` schema. Add a test for them in `supabase/tests/database`.

Migrations reach the hosted project through GitHub Actions (`.github/workflows/database.yml`): every push that touches `supabase/` runs the tests and the linter on a fresh local database, and a push to `main` then applies the new migrations. It needs the repository secrets `SUPABASE_ACCESS_TOKEN` and `SUPABASE_DB_PASSWORD`. Phones update later than the database, so a migration must keep working with the app that is already installed: add columns, don't rename or drop them.

The function `parse-reminder`, which turns a sentence into a reminder with Gemini, is not deployed automatically. It allows 50 calls per user and day, which it counts in the database, so deploy it after the migration has been applied:

```shell
npx supabase functions deploy parse-reminder --remote=lfbkfasvzpgafbwxsrfc
```

The unit tests and Android lint also run in GitHub Actions (`.github/workflows/app.yml`) when app code changes, for pull requests and on `main`.

Pushing a version tag such as `v0.5.0` builds the signed app in GitHub Actions (`.github/workflows/release.yml`) and publishes a GitHub release with `rehminder-0.5.0.apk`. The tag must match `versionName`, and an annotated tag's message (`git tag -a v0.5.0 -m "..."`) becomes the release notes. It needs the repository secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` and `PLACES_API_KEY`.

## Add a language

1. Copy `shared/src/commonMain/composeResources/values/strings.xml` to a new folder such as `values-fr` and translate the texts.
2. Add the language to `androidApp/src/main/res/xml/locales_config.xml`.

A test fails if a translation is incomplete or the second step is missing.
