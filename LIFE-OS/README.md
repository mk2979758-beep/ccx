# LIFE OS

Native Android productivity app (Kotlin + Jetpack Compose). Fully offline: no backend, no accounts, no API keys, no ads, no internet permission.

> **Build status: NOT yet compiled.** The code was written and statically reviewed, but the environment it was produced in had no Android SDK or network, so `gradle assembleDebug` has not been run. Expect to fix a few compile errors on the first CI run (see "First build" below).

## Build the APK without Android Studio (GitHub Actions)

1. Create a new GitHub repository.
2. Extract this ZIP so that `app/`, `build.gradle.kts`, `settings.gradle.kts` and `.github/` sit at the **repository root** (no extra `LIFE OS/` folder), then push.
3. Open the **Actions** tab → **Build LIFE OS debug APK** → run it (it also runs on every push).
4. When it finishes, download the **LIFE-OS-debug-apk** artifact, unzip it, and install `app-debug.apk` on your phone (allow "install unknown apps" for your file manager or browser).

The workflow runs `gradle assembleDebug` from the repo root with JDK 17 and Gradle 8.7, after checking that `app/src/main/AndroidManifest.xml` exists.

### First build
If the workflow fails, open the failed step's log, copy the Kotlin error lines and fix or send them to whoever is helping you. Most first-build failures of unbuilt Compose code are small (a missing import or a changed signature).

### Gradle wrapper note
`gradlew`/`gradlew.bat` are small launchers that use `gradle-wrapper.jar` if present, else the system `gradle`. The official wrapper JAR is a binary that could not be generated offline. To create it locally: `gradle wrapper --gradle-version 8.7`. CI does not need it.

## First run
1. Open **Analytics** and grant **Usage access** to see real phone-usage data.
2. Optional: in **Focus Mode**, choose apps to restrict and enable **LIFE OS Focus Guard** (Accessibility).
3. Create a goal (Home → More → Goals) to show the countdown card on Home.
4. Timetable → **Plan my day**, e.g. "I have 2 hours in the morning, 1 hour in the afternoon and 3 hours in the evening. I want to improve English, Python and Mathematics."

## Project layout
```
app/src/main/java/com/lifeos/app/
  MainActivity.kt, AppVM.kt          entry point, navigation, central ViewModel
  data/   Db.kt, Settings.kt         Room database + DataStore preferences
  core/   FocusStore/Service, BlockerService, BlockActivity, BootReceiver,
          Reminders, UsageRepo, Local.kt (planner, summariser, quiz, opportunity cost)
  ui/     Theme, Components (glass system), Home, Timetable, Analytics, Skills,
          FocusScreen, Goals, Habits, Reports, Appearance, SettingsScreen
```
