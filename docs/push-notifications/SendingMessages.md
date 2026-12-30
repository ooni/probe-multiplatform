# Push Notifications: Sending Messages

Part of [Push Notifications](../PushNotifications.md).

Payload fields are described in [Message Format](MessageFormat.md), and topics in
[Targeting](Targeting.md).

* [Sending with the FCM API](#sending-with-the-fcm-api)
* [Use cases](#use-cases)
* [Sending from the Firebase console](#sending-from-the-firebase-console)
* [Delivery reports](#delivery-reports)

## Sending with the FCM API

Messages are sent with the
[FCM HTTP v1 API](https://firebase.google.com/docs/reference/fcm/rest/v1/projects.messages/send)
using a token of the sender service account (see
[Setup: create the sender service account](Setup.md#create-the-sender-service-account)).

```sh
# Use the project that holds Firebase. In Cloud Shell, this is the selected project.
export PROJECT_ID=$(gcloud config get-value project)
export SA_EMAIL="ooni-push-sender@$PROJECT_ID.iam.gserviceaccount.com"

send_push() {
  local token
  token=$(gcloud auth print-access-token --impersonate-service-account="$SA_EMAIL") || return 1
  curl -sS -X POST \
    -H "Authorization: Bearer $token" \
    -H "Content-Type: application/json" \
    -d @"$1" \
    "https://fcm.googleapis.com/v1/projects/$PROJECT_ID/messages:send"
}

send_push message.json
```

A successful response looks like `{"name": "projects/<PROJECT_ID>/messages/123456789"}`.

Rules for every message:

* Use a new `id` for every message. Reusing an id means devices that already saw it drop it.
* Write `title` and `body` in the language of the target audience. Combine the country topic
  with a language topic when needed.
* Keep `body` short. Long text is shown expanded, but the first line must make sense alone.
* Set `fcm_options.analytics_label` to a campaign name, for example `2026-12-ir-test`. Messages
  sent through the API only appear in the Firebase console reports when they have a label. See
  [Delivery reports](#delivery-reports).

## Use cases

Each example is a complete `message.json`.

### Announcement to everyone

```json
{
  "message": {
    "topic": "all",
    "fcm_options": { "analytics_label": "2026-12-announcement" },
    "android": { "priority": "normal", "ttl": "604800s" },
    "data": {
      "schema": "1",
      "id": "2026-12-announcement-001",
      "title": "OONI Probe 6.4 is out",
      "body": "Update to get the latest tests and fixes."
    }
  }
}
```

### Link to an OONI page (`open_url`)

```json
{
  "message": {
    "topic": "all",
    "fcm_options": { "analytics_label": "2026-12-report" },
    "android": { "priority": "normal", "ttl": "604800s" },
    "data": {
      "schema": "1",
      "id": "2026-12-report-001",
      "title": "New OONI report",
      "body": "Read our latest findings on internet censorship.",
      "action": "open_url",
      "target": "https://ooni.org/reports/"
    }
  }
}
```

### Ask a country to test websites, in several languages

Publish an OONI Run link with the websites first, then send its id with `add_descriptor`. The
`title_intl` and `body_intl` keys carry the translations; see
[Translations](MessageFormat.md#translations).

```json
{
  "message": {
    "topic": "cc_IR",
    "fcm_options": { "analytics_label": "2026-12-ir-test" },
    "android": { "priority": "high", "ttl": "86400s" },
    "data": {
      "schema": "1",
      "id": "2026-12-ir-test-001",
      "title": "Help test websites in Iran",
      "body": "Reports say these sites are blocked. Tap to test them.",
      "title_intl": "{\"fa\":\"<Persian title>\"}",
      "body_intl": "{\"fa\":\"<Persian body>\"}",
      "action": "add_descriptor",
      "target": "10002",
      "expires_at": "2026-12-05T00:00:00Z"
    }
  }
}
```

### Promote an OONI Run link (`add_descriptor`)

```json
{
  "message": {
    "topic": "cc_BR",
    "fcm_options": { "analytics_label": "2026-12-br-run-link" },
    "android": { "priority": "normal", "ttl": "259200s" },
    "data": {
      "schema": "1",
      "id": "2026-12-br-run-link-001",
      "title": "Nova lista de testes",
      "body": "Adicione a lista de sites para as eleições.",
      "action": "add_descriptor",
      "target": "10001"
    }
  }
}
```

Replace `10001` with the real OONI Run link id.

### Time-limited campaign (`expires_at`)

Set both `android.ttl` (FCM stops delivering) and `expires_at` (the app stops showing). A device
that receives the message after `expires_at`, for example because its clock is ahead, drops it.

```json
"android": { "ttl": "21600s" },
"data": { "...": "...", "expires_at": "2026-12-03T18:00:00Z" }
```

### Several countries, one language

```json
"condition": "('cc_DE' in topics || 'cc_AT' in topics || 'cc_CH' in topics) && 'lang_de' in topics"
```

### Android only

```json
"topic": "platform_android"
```

### Single test device

Any app instance can subscribe to any topic name, so do not rely on a "secret" test topic. Send
straight to one device token instead. Print the token from a debug build (for example with a temporary
log line in `FcmPushNotifications`), then:

```json
{
  "message": {
    "token": "<device token>",
    "data": { "schema": "1", "id": "dev-001", "title": "Test", "body": "Hello" }
  }
}
```

Or use the Firebase console *Send test message* with that token.

## Sending from the Firebase console

*Firebase console > Messaging > New campaign > Notifications.* This is useful for quick checks,
but it always adds a `notification` block, so it behaves differently from data-only messages.

1. **Notification:** title and text.
2. **Target:** *Topic*, for example `all` or `cc_IT`.
3. **Scheduling:** *Now*, or a scheduled time.
4. **Additional options:**
   * Android notification channel: `announcements`
   * Custom data (optional): `schema`, `id`, `action`, `target`, `expires_at` as in
     [Message Format](MessageFormat.md)
   * Expires: how long FCM keeps trying to deliver.
5. **Review > Publish.**

Behavior:

```mermaid
flowchart TD
    M["Message arrives"] --> K{"Has a notification block?<br/>Firebase console messages always do"}
    K -->|"no, data-only"| APP["App code runs<br/>in foreground and background"]
    K -->|yes| FG{"App in foreground?"}
    FG -->|yes| APP
    FG -->|no| SYS["Android shows it directly<br/>App code does not run"]
    APP --> C["Checks: enabled, valid, expired, duplicate"]
    C --> SHOW["App shows the notification<br/>Tap runs the action"]
    SYS --> OPEN["Tap only opens the app"]
```

| App state           | Who shows the notification | Duplicate and expiry checks | Tap action     |
|---------------------|----------------------------|-----------------------------|----------------|
| Foreground          | The app                    | Yes                         | Runs           |
| Background / killed | Android (FCM SDK)          | No                          | Only opens the app |

Without custom data, the app uses the console title and text and the FCM message id. Use the
[FCM API](#sending-with-the-fcm-api) for production messages that use actions or expiry.

## Delivery reports

The **Campaigns** list in the Firebase console only shows campaigns created in the console.
Messages sent through the API never appear there. This is how Firebase works.

Delivery data for API messages is in *Firebase console > Messaging > Reports*:

* It shows daily counts per platform, for example messages accepted and delivered.
* API messages are grouped by `fcm_options.analytics_label`. Messages without a label are only
  counted in the totals.
* Data appears with a delay, often up to about a day.

```json
{
  "message": {
    "condition": "'cc_IR' in topics && 'lang_fa' in topics",
    "fcm_options": { "analytics_label": "2026-12-ir-test" },
    "android": { "priority": "high", "ttl": "86400s" },
    "data": { "schema": "1", "id": "2026-12-ir-fa-001", "title": "...", "body": "..." }
  }
}
```

Label rules:

* Up to 50 characters: letters, digits, `-`, `_`, `.` and `~`.
* Use one label per campaign, and reuse it for every message of that campaign (for example the
  Persian message and the English fallback), so the report shows the campaign as one line.
* Use a new label for each campaign. Do not reuse the message `id`: the `id` must be unique per
  message, the label groups several messages.

What the reports cannot show:

* **Impressions and opens.** These need Firebase Analytics, which the app does not include on
  purpose. Expect delivery counts only.
* **Devices or tokens.** With topics, nobody (OONI included) gets a list of recipients.

Other ways to check a send:

* **Right away:** a response like `{"name": "projects/<PROJECT_ID>/messages/<number>"}` means FCM
  accepted the message. It does not mean any device received it.
* **On a test device:** `adb logcat | grep -E "Push message|FirebaseMessaging"`. See the testing
  checklist in [Push Notifications](../PushNotifications.md#testing-checklist).
* **From a script:** the
  [FCM Data API](https://firebase.google.com/docs/cloud-messaging/understand-delivery)
  returns the same delivery data, grouped by analytics label:

  ```sh
  APP_ID=<release Firebase app id, for example 1:123456789012:android:aaaa>
  curl -sS \
    -H "Authorization: Bearer $(gcloud auth print-access-token --impersonate-service-account="$SA_EMAIL")" \
    "https://fcmdata.googleapis.com/v1beta1/projects/$PROJECT_ID/androidApps/$APP_ID/deliveryData"
  ```

  Enable it first with `gcloud services enable fcmdata.googleapis.com`. The service account may
  need the *Firebase Cloud Messaging Data Viewer* role (or another role with read access to FCM
  data) for this call.

