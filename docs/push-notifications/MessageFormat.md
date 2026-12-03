# Push Notifications: Message Format

Part of [Push Notifications](../PushNotifications.md).

For who receives a message, see [Targeting](Targeting.md). For how to send it, see
[Sending Messages](SendingMessages.md).

Send **data-only** messages: put everything in `data`, and do not add a `notification` block.
All values are strings.

| Key          | Required | Description                                                                 |
|--------------|----------|-----------------------------------------------------------------------------|
| `schema`     | no       | Payload version. Currently `"1"`. Unknown versions show the text but run no action. |
| `id`         | yes      | Unique message id. The app drops ids it has already shown (last 50).        |
| `title`      | yes      | Notification title, already translated.                                    |
| `body`       | no       | Notification text, already translated.                                      |
| `action`     | no       | `none` (default), `open_url`, `run_urls` or `add_descriptor`.               |
| `target`     | depends  | Argument of the action. See below.                                          |
| `expires_at` | no       | ISO-8601 instant, for example `2026-12-31T23:59:59Z`. Not shown after this. |

Actions run when the user taps the notification:

| `action`         | `target`                                  | Result                                         |
|------------------|-------------------------------------------|------------------------------------------------|
| `none`           | —                                         | Opens the app.                                 |
| `open_url`       | `https` URL on `ooni.org`, `ooni.io` or a subdomain | Opens the page in the browser.       |
| `run_urls`       | one website URL                           | Opens the "test websites" screen with the URL. |
| `add_descriptor` | OONI Run link id (`[A-Za-z0-9_-]{1,64}`)  | Opens the "add OONI Run link" screen.          |

If the target is invalid (for example `http://`, another domain, a port or `user@` in the URL),
the app still shows the notification but tapping it only opens the app. `MainActivity` checks the
target again when it opens, because other apps can start it.

Outside `data`, set `fcm_options.analytics_label` to group the message in the Firebase console
reports (see [Delivery reports](SendingMessages.md#delivery-reports)).

Also set `android.ttl` so old messages are not delivered to devices that were offline for a long
time, and `android.priority` to `high` for time-sensitive messages.
