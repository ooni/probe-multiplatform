# Push Notifications

OONI Probe can receive announcements through push notifications, for example to ask users in a
country to test websites during a censorship event.

Scope:

* **Android, `full` flavor, OONI Probe only** (`-Porganization=ooni`). Uses Firebase Cloud
  Messaging (FCM).
* The `fdroid` and `xperimental` flavors, the News Media Scan (DW) app, iOS and desktop do not
  include Firebase. They use a no-op implementation, and the setting is hidden.
* **Opt-in.** Nothing is registered with Firebase until the user turns on
  *Settings > Privacy > Receive OONI announcements*.

The documents below cover the whole flow: creating the Google Cloud service account and Firebase apps,
configuring the build, sending messages for each use case, and testing.

## Documents

| Document | Contents |
|----------|----------|
| [Setup and Build Configuration](push-notifications/Setup.md) | Google Cloud service account (Cloud Shell), Firebase apps, API key, Gradle properties, CI secrets. |
| [Message Format](push-notifications/MessageFormat.md) | Payload fields, actions and target validation. |
| [Targeting](push-notifications/Targeting.md) | Topics and topic conditions. |
| [Sending Messages](push-notifications/SendingMessages.md) | FCM API, examples for each use case, Firebase console. |

On this page:

* [How it works](#how-it-works)
* [Testing checklist](#testing-checklist)
* [Troubleshooting](#troubleshooting)
* [Privacy](#privacy)
* [Source files](#source-files)

## How it works

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant App as OONI Probe app
    participant FCM as Firebase Cloud Messaging
    participant Sender as Sender (curl or back-end)

    User->>App: Turn on "Receive OONI announcements"
    App->>FCM: Enable auto-init, create token
    App->>FCM: Subscribe to all, platform_android, cc_IT, lang_it
    Note over App,FCM: The token and topics stay between the app and FCM

    Sender->>FCM: POST messages:send (service account token)<br/>condition: 'cc_IT' in topics && 'lang_it' in topics
    FCM->>App: Data message
    App->>App: ReceivePushMessage checks
    App->>User: Notification in "OONI announcements"
    User->>App: Tap
    App->>App: Run action (open_url or add_descriptor)
```

What the app does with an incoming message:

```mermaid
flowchart TD
    M["OoniMessagingService.onMessageReceived"] --> E{"Push notifications<br/>enabled?"}
    E -->|no| D1["Drop: disabled"]
    E -->|yes| V{"Has id and title?"}
    V -->|no| D2["Drop: invalid payload"]
    V -->|yes| X{"expires_at in the past?"}
    X -->|yes| D3["Drop: expired"]
    X -->|no| S{"id already seen?<br/>last 50 ids"}
    S -->|yes| D4["Drop: duplicate"]
    S -->|no| P{"System notifications<br/>allowed?"}
    P -->|no| D5["Not shown"]
    P -->|yes| N["Show notification"]
    N -->|tap| T{"Target valid<br/>for the action?"}
    T -->|no| O["Open the app"]
    T -->|yes| A["Run the action"]
```

* **Targeting uses FCM topics.** The app subscribes itself to `all`, `platform_android`,
  `cc_<COUNTRY>` and `lang_<language>`. The device token is never sent to OONI, and OONI does not
  keep a list of devices.
* **Messages are data-only.** The app builds and shows the notification itself, so it can drop
  duplicates and expired messages and validate actions.
* **Firebase is initialized manually** from build-time values. The project does not use the
  google-services Gradle plugin or a committed `google-services.json`.
* **Auto-init is off.** `FirebaseInitProvider` is removed, and `firebase_messaging_auto_init_enabled`
  is `false` in the manifest. Analytics collection and BigQuery delivery metrics are off.

App lifecycle:

```mermaid
stateDiagram-v2
    [*] --> Off
    Off --> On: User turns the setting on
    On --> On: Country or language changes, swap topics
    On --> On: New token, subscribe again
    On --> Off: User turns the setting off, unsubscribe and delete token
    On --> StaleProvider: User clears app storage
    StaleProvider --> Off: Next app start, delete token

    state "Off: no token, no topics" as Off
    state "On: token and topics" as On
    state "Setting lost, FCM still enabled" as StaleProvider
```

| Event                                   | What the app does                                                                 |
|-----------------------------------------|-----------------------------------------------------------------------------------|
| User turns the setting on               | Enables FCM auto-init, creates a token, subscribes to its topics.                 |
| Country or app language changes        | Subscribes to the new topic and unsubscribes from the old one.                    |
| A subscription fails (for example, offline) | Not stored, so it is retried on the next change or app start.               |
| FCM issues a new token (`onNewToken`)   | Forgets the stored topics and subscribes again.                                   |
| User turns the setting off              | Unsubscribes from all topics, deletes the token and disables auto-init.           |
| Deleting the token fails (for example, offline) | FCM stays enabled, so it is retried on the next app start. Messages received until then are dropped. |
| User clears app storage                 | On next start, the app sees FCM is still enabled and disables it (deletes token). |

The country comes from the last measured network (`network.country_code`), so a new install has
no country topic until it runs its first measurement. `ZZ` and `XX` (unknown) are skipped.

## Testing checklist

Use a device or emulator with Google Play services (a *Google APIs* or *Google Play* system
image).

```sh
./gradlew :androidApp:installFullDebug
adb logcat | grep -E "Push (notifications|message)|FirebaseMessaging"
```

1. **Opt in.** Allow notifications when asked (Android 13+). Turn on *Settings > Privacy >
   Receive OONI announcements*. Logcat shows `Push notifications: subscribed to all`, then
   `platform_android`, `lang_..` and, after a measurement, `cc_..`.
2. **Broadcast.** Send the [announcement](push-notifications/SendingMessages.md#announcement-to-everyone) example. A notification appears in the *OONI announcements* channel.
3. **Background.** Close the app (swipe it away) and send again with a new `id`. The notification
   appears.
4. **Duplicate.** Send the same `id` again. Logcat: `Push message <id> dropped: duplicate`.
5. **Expired.** Send with `expires_at` in the past. Logcat: `dropped: expired`.
6. **open_url.** Send the [open_url](push-notifications/SendingMessages.md#link-to-an-ooni-page-open_url) example and tap. The browser opens the page.
7. **Invalid URL.** Send `open_url` with `http://ooni.org` or `https://example.com`. Tapping only
   opens the app.
8. **Translations.** Send the [translated](push-notifications/SendingMessages.md#ask-a-country-to-test-websites-in-several-languages) example to your own country topic, with
   a `title_intl` and `body_intl` entry for the app language. The translated text shows. Change the
   app language to one without a translation and send again with a new `id`: the default text
   shows.
9. **add_descriptor.** Send the [add_descriptor](push-notifications/SendingMessages.md#promote-an-ooni-run-link-add_descriptor) example with a real id and tap. The add link screen opens.
10. **Language change.** Change the app language in settings. Logcat shows the new `lang_`
    subscription and the old one removed.
11. **Opt out.** Turn the setting off. Logcat shows unsubscribes. Send the [announcement](push-notifications/SendingMessages.md#announcement-to-everyone) example with a new `id`:
    nothing arrives. Logcat: `dropped: push notifications are disabled` may appear if a message
    was already in flight.
12. **Clear storage.** With the setting on, clear app storage, open the app, and send again:
    nothing arrives, because the app deleted the token on start.
13. **Notifications blocked.** Block the app's notifications in system settings. Messages arrive
    but nothing is shown.

Inspect the state on the device (debug builds):

```sh
P=org.openobservatory.ooniprobe.dev
adb shell run-as $P cat shared_prefs/com.google.firebase.messaging.xml   # auto_init true/false
adb exec-out run-as $P cat files/probe.preferences_pb | strings | grep -E "cc_|lang_|platform_"
```

## Troubleshooting

| Symptom                                                         | Cause and fix                                                                                     |
|-----------------------------------------------------------------|---------------------------------------------------------------------------------------------------|
| Setting not visible                                             | Build has no Firebase values, or is not `full` + `organization=ooni`. Logcat: `Push notifications unavailable`. |
| No `subscribed to` lines                                        | No network, Google Play services missing or outdated, or a wrong API key restriction.            |
| `Push message dropped: invalid payload (keys=[...])`            | `id` or `title` is missing from `data`.                                                           |
| `Push message ... dropped: duplicate`                           | `id` was already used. Use a new id.                                                              |
| Message sent but nothing in logcat                              | Wrong topic or condition, the subscription was just created (wait a few minutes), or `ttl` expired. |
| Notification shows but tap does nothing                         | `target` is invalid for the `action`, or the message came from the console while the app was in the background. |
| `FirebaseMessaging: Unable to log event: analytics library is missing` | Expected. FCM tries to log campaign stats, and the app does not include Analytics.          |
| `Failed to impersonate ... iam.serviceAccounts.getAccessToken` | Your user has no `roles/iam.serviceAccountTokenCreator` on the service account (project Owner does not include it). Check with `gcloud iam service-accounts get-iam-policy`. Right after adding the binding, wait up to about 7 minutes. |
| `NOT_FOUND: ... Gaia id not found for email`, then `401 CREDENTIALS_MISSING` | `PROJECT_ID` or `SA_EMAIL` points to a service account that does not exist, for example the doc's sample project id. Set `PROJECT_ID` to the real project. |
| API messages missing from the Firebase console | Expected: the Campaigns list only shows console campaigns. Add `fcm_options.analytics_label` and look in *Messaging > Reports* (see [Delivery reports](push-notifications/SendingMessages.md#delivery-reports)). |
| `403 PERMISSION_DENIED` from the API                            | The service account lacks `roles/firebasecloudmessaging.admin`, or your user lacks `roles/iam.serviceAccountTokenCreator` on it. |
| `404 Requested entity was not found`                            | Wrong `PROJECT_ID`, or sending to a token that no longer exists.                                 |

## Privacy

* Opt-in only. The setting is off by default.
* No device token, country or language is sent to OONI. Topic subscriptions (country and app
  language) are known to Google.
* Opting out deletes the token, so the device can no longer be reached.
* Firebase Analytics is not included, and delivery metrics export is off.
* The setting description tells users that Firebase is used and what is shared.
* Update the OONI Probe privacy policy before releasing this feature.

## Source files

| File | Purpose |
|------|---------|
| [`PushNotifications.kt`](../composeApp/src/commonMain/kotlin/org/ooni/probe/shared/push/PushNotifications.kt) | Platform interface and no-op implementation. |
| [`PushMessage.kt`](../composeApp/src/commonMain/kotlin/org/ooni/probe/data/models/PushMessage.kt) | Payload parsing and action validation. |
| [`PushTopics.kt`](../composeApp/src/commonMain/kotlin/org/ooni/probe/domain/push/PushTopics.kt) | Topic names. |
| [`ObserveAndConfigurePushNotifications.kt`](../composeApp/src/commonMain/kotlin/org/ooni/probe/domain/push/ObserveAndConfigurePushNotifications.kt) | Keeps opt-in and topics in sync with FCM. |
| [`ReceivePushMessage.kt`](../composeApp/src/commonMain/kotlin/org/ooni/probe/domain/push/ReceivePushMessage.kt) | Enabled, expiry and duplicate checks. |
| [`FcmPushNotifications.kt`](../androidApp/src/fullOoni/kotlin/org/ooni/probe/push/FcmPushNotifications.kt) | Firebase initialization and topic calls. |
| [`OoniMessagingService.kt`](../androidApp/src/fullOoni/kotlin/org/ooni/probe/push/OoniMessagingService.kt) | Receives messages and new tokens. |
| [`fullOoni/AndroidManifest.xml`](../androidApp/src/fullOoni/AndroidManifest.xml) | Service, auto-init off, analytics off. |
| [`PushNotificationPresenter.kt`](../androidApp/src/main/kotlin/org/ooni/probe/push/PushNotificationPresenter.kt) | Channel and notification. |
| [`MainActivity.kt`](../androidApp/src/main/kotlin/org/ooni/probe/MainActivity.kt) | Runs the action on tap. |
| [`androidApp/build.gradle.kts`](../androidApp/build.gradle.kts) | Flavor gating and Firebase build values. |
