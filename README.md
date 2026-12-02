# OONI Probe Multiplatform App

[![OONI Probe Android](https://github.com/ooni/probe/blob/master/images/OONIProbeLogo.png?raw=true)](https://ooni.org)

<p align="center">
  <a href="https://slack.openobservatory.org/"><img alt="slack" src="https://slack.openobservatory.org/badge.svg"/></a>
  <a href="https://github.com/ooni/probe-multiplatform/issues"><img alt="open issues" src="https://img.shields.io/github/issues/ooni/probe-multiplatform"/></a>
  <a href="https://mastodon.social/@ooni"><img alt="Mastodon Follow" src="https://img.shields.io/mastodon/follow/1106799?domain=mastodon.social&style=flat&label=mastodon"/></a>
  <a href="https://x.com/OpenObservatory"><img alt="X (formerly Twitter) Follow" src="https://img.shields.io/twitter/follow/openobservatory?style=flat&label=X%20(formerly%20Twitter)"/></a>
  <a href="https://bsky.app/profile/ooni.org"><img alt="Bluesky followers" src="https://img.shields.io/bluesky/followers/ooni.org?style=flat&label=bluesky"/></a>
</p>

Multiplatform (Android, iOS and Desktop) version of the Probe app.

**Releases**

[![Probe Android @ Google Play](https://img.shields.io/endpoint?color=2D638B&logo=google-play&logoColor=8DD8F8&url=https%3A%2F%2Fplay.cuzi.workers.dev%2Fplay%3Fi%3Dorg.openobservatory.ooniprobe%26gl%3DUS%26hl%3Den%26l%3DProbe%2520Android%2520%2540%2520Google%2520Play%26m%3D%24version)](https://play.google.com/store/apps/details?id=org.openobservatory.ooniprobe)<br/>
[![Probe Android @ F-Droid](https://img.shields.io/f-droid/v/org.openobservatory.ooniprobe?logo=fdroid&logoColor=8DD8F8&label=Probe%20Android%20%40%20F-Droid&color=2D638B)](https://f-droid.org/en/packages/org.openobservatory.ooniprobe/)<br/>
[![Probe iOS @ App Store](https://img.shields.io/itunes/v/1199566366?logo=appstore&logoColor=8DD8F8&label=Probe%20iOS%20%40%20App%20Store&color=2D638B)](https://apps.apple.com/us/app/ooni-probe/id1199566366)<br/>
[![Probe Desktop @ App Store](https://img.shields.io/itunes/v/6762281670?logo=appstore&logoColor=8DD8F8&label=Probe%20Desktop%20%40%20App%20Store&color=2D638B)](https://apps.apple.com/app/ooni-probe-desktop/id6762281670) <br/>
[![NMS Android @ Google Play](https://img.shields.io/endpoint?color=D32625&logo=google-play&logoColor=D32625&url=https%3A%2F%2Fplay.cuzi.workers.dev%2Fplay%3Fi%3Dcom.dw.ooniprobe%26gl%3DDE%26hl%3Den%26l%3DNMS%2520Android%2520%2540%2520Google%2520Play%26m%3D%24version)](https://play.google.com/store/apps/details?id=com.dw.ooniprobe)</br>
[![NMS iOS @ App Store](https://img.shields.io/itunes/v/6738992797?logo=appstore&logoColor=D32625&label=NMS%20iOS%20%40%20App%20Store&color=D32625)](https://apps.apple.com/us/app/news-media-scan/id6738992797)

**CI Status**

[![Validate](https://github.com/ooni/probe-multiplatform/actions/workflows/validate.yml/badge.svg)](https://github.com/ooni/probe-multiplatform/actions/workflows/validate.yml)
[![Android Instrumented Tests](https://github.com/ooni/probe-multiplatform/actions/workflows/run_android_instrumented_tests.yml/badge.svg)](https://github.com/ooni/probe-multiplatform/actions/workflows/run_android_instrumented_tests.yml)

## Project structure

* `composeApp` is for code that will be shared across your Compose Multiplatform applications.
  It contains several subfolders:
  - `commonMain` is for code that’s common for all targets.
  - `androidMain` Android-specific code
  - `iosMain` iOS-specific code written in Kotlin
  - `desktopMain` Desktop-specific code
  - `dwMain` News Media Scan specific Branding and customization
  - `ooniMain` OONI Probe specific Branding and customization

  See [`docs/Distribution.md`](docs/Distribution.md) for a full comparison of
  the `ooni`/`dw` organizations, the desktop distribution channels, and the
  Apple App Store-specific restrictions.

* `probeCore` is a UI-free Kotlin Multiplatform library holding the engine, passport, storage, and
  run/upload orchestration shared by the apps and the CLI. It carries no Compose/UI/navigation
  dependencies, so non-Compose front-ends such as the CLI can reuse it. Its `CoreDependencies`
  wires the core graph; `composeApp`'s `ComposeDependencies` extends it with the app-only use cases
  and the view models.

  Where a use case goes:
  - `probeCore`: no Compose, resources, navigation or UI types, and useful to a headless host:
    running and submitting measurements, credentials, check-in, autorun, results, descriptors,
    preferences, proxy, GeoIP.
  - `composeApp`: depends on Compose/resources/UI types, or is an app-only feature: settings and
    stats screens, articles and findings, app review, run at startup, support email and log
    sharing, VPN warning, storage usage.

  UI presentation helpers on core models (titles, icons, colors, string resources) live in
  `composeApp` under `org.ooni.probe.ui.models`.

* `cliApp` is the `ooniprobe` JVM command-line application (Clikt). It depends **only** on `probeCore`
  (never `composeApp`). See `cliApp/README.md`.

* `androidApp` and `desktopApp` are the Android and desktop application shells around `composeApp`.

* `iosApp` contains the iOS application configuration and the engine integration written in Swift

* `.github` contains the Continuous Integration configuration for Github

* `gradle/libs.versions.toml` specifies the versions of the plugins and dependencies used across
  the different modules.

## Build, Install, and Run

To build, install, and run your application, use the following commands:

- For OONI Probe:
  ```
  ./gradlew runDebug -Porganization=ooni
  ```

- For News Media Scan:
  ```
  ./gradlew runDebug -Porganization=dw
  ```

There is a custom gradle task(`copyBrandingToCommonResources`) that is used to copy brand specific
resources to the common resources folder. This task is called before the `preBuild` task.

## Creating Run Configurations in Android Studio

Configure run configurations for easy execution within Android Studio:

### OONI Probe Android Configuration

1. Click the **Plus (+)** sign in the top left corner of the "Run/Debug Configurations" dialog.
2. Choose 'Gradle'.
3. Configure with the following:
- **Name:** OONI_Probe
- **Run:** :composeApp:runDebug -Porganization=ooni

### News Media Scan Android Configuration

1. Repeat the steps for creating a new configuration.
2. Configure with the following:
- **Name:** News_Media_Scan
- **Run:** :composeApp:runDebug -Porganization=dw

### OONI Probe iOS Configuration

The "Run/Debug Configurations" already has the proper configuration and you just need to select the
XCode Project Scheme `OONIProbe` and run it.

### News Media Scan iOS Configuration

The "Run/Debug Configurations" already has the proper configuration and you just need to select the
XCode Project Scheme `NewsMediaScan` and run it.

### Switching between OONI Probe and News Media Scan

- Ensure you can run clean and build the project successfully.
- Run `pod install` in the `iosApp` directory.

## Testing

Common tests (tests inside `commonTest`) only run on the iOS Simulator.
Choosing the option `android (local)` won't work. This is a current
[issue](https://www.jetbrains.com/help/kotlin-multiplatform-dev/compose-test.html#f03e048) with
the official testing library.

The UI-free `probeCore` and `cliApp` tests and the `composeApp` tests run on the JVM without a
device or simulator:

```
./gradlew :cliApp:test :probeCore:desktopTest :composeApp:desktopTest
```

Test fixtures shared by both modules (in-memory database and DataStore, a fake engine bridge) live
in `probeCore/src/{common,desktop,ios}TestFixtures`. Both modules add those folders to their test
source sets with `kotlin.srcDir(...)`, so a fixture is written once and compiled into each module's
tests.

The model factories live in `probeCore/src/commonTestFactories`. `probeCore` compiles them into its
tests; `composeApp` compiles them into its main code, because the apps use them (through
`DatabaseHelper`) to seed data for the store screenshots.

The Kotlin Multiplatform library modules share their opt-ins (`sharedOptIns`), test task setup
(`configureTestTasks()`) and per-OS desktop native libraries (`desktopNativeLibrary(...)`) through
helpers in `buildSrc/src/main/kotlin/BuildUtils.kt`, and their dependencies through version
catalog bundles.

## Translations

[![Translation status](https://localizationlab.weblate.cloud/widget/ooni/app-strings-common-xml/287x66-grey.png)](https://localizationlab.weblate.cloud/engage/ooni/)

The app is translated by the community through [Localization Lab's Weblate](https://localizationlab.weblate.cloud/projects/ooni/probe/)
([Guidelines](https://github.com/ooni/translations/blob/master/Guidelines%20for%20OONI%20Probe.md)).

**Important Note:** Any Pull Request that introduces new strings into the app should be
reviewed by @agrabeli. The Pull Request should include screenshots showing the strings in context.

New or updated strings on the default version of the `strings-common.xml` and
`strings-organization.xml` files are automatically uploaded to Weblate when a Pull Request is
merged into the `main` branch.

Weblate automatically creates Pull Requests with the latest translation changes to keep the app
up-to-date.

### Metadata

Metadata such as Store Listing copy and screenshots are located in the `metadata` root folder.
Weblate also maintains those translations automatically.

Inside `fastlane/metadata` are only symbolic links mapping the locales supported by Google Play or
Apple App Store to the Weblate locales. Changes should only be made to the root `metadata` folder.
