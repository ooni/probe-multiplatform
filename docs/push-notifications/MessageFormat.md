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
| `title`      | yes      | Default notification title. Shown when no translation matches.              |
| `body`       | no       | Default notification text. Shown when no translation matches.               |
| `title_intl` | no       | Translated titles, as a JSON object in a string. See below.                 |
| `body_intl`  | no       | Translated texts, as a JSON object in a string. See below.                  |
| `action`     | no       | `none` (default), `open_url` or `add_descriptor`.                           |
| `target`     | depends  | Argument of the action. See below.                                          |
| `expires_at` | no       | ISO-8601 instant, for example `2026-12-31T23:59:59Z`. Not shown after this. |

Actions run when the user taps the notification:

| `action`         | `target`                                  | Result                                         |
|------------------|-------------------------------------------|------------------------------------------------|
| `none`           | —                                         | Opens the app.                                 |
| `open_url`       | `https` URL on `ooni.org`, `ooni.io` or a subdomain | Opens the page in the browser.       |
| `add_descriptor` | OONI Run link id (`[A-Za-z0-9_-]{1,64}`)  | Opens the "add OONI Run link" screen.          |

To ask people to test websites, publish an OONI Run link with the URLs and send it with
`add_descriptor`. The link can be tested and updated, and it can hold any number of URLs.

If the target is invalid (for example `http://`, another domain, a port, `user@` or a backslash in
the URL),
the app still shows the notification but tapping it only opens the app. `MainActivity` checks the
target again when it opens, because other apps can start it.

## Translations

One message can carry the text in several languages. Add `title_intl` and `body_intl` next to
the default `title` and `body`. They use the same format as the `name_intl` and
`description_intl` fields of OONI Run descriptors (see
`composeApp/src/ooniMain/composeResources/files/assets/descriptors.json`): an object from
language code to text, with codes such as `fa`, `es`, `pt_BR`, `zh_CN` or `sr_Cyrl`.

FCM `data` values must be strings, so send the object as a JSON-encoded string:

```json
"title_intl": "{\"fa\":\"<Persian title>\",\"pt_BR\":\"<Portuguese title>\"}"
```

The app picks the text with the same rules as descriptor names, using the app language (the one
picked in the app settings, or the system language). Title and body are picked separately:

1. The language and region, for example `pt_BR`.
2. The language alone, for example `pt`.
3. Another region of the same language, for example `pt_BR` for `pt_PT`.
4. If the app language is not one the app supports, `en`.
5. The default `title` or `body`.

Empty translations and invalid JSON are ignored. Write the default `title` and `body` in English,
or in the language most of the audience reads.

The whole `data` block must stay under the FCM limit of 4096 bytes. Persian, Russian or Chinese
text takes 2 to 3 bytes per character, so only a few translations fit. For more languages, send
one message per language with [language topics](Targeting.md) instead.

Older app versions ignore the translation keys and show the default text.

## Delivery options

Outside `data`, set `fcm_options.analytics_label` to group the message in the Firebase console
reports (see [Delivery reports](SendingMessages.md#delivery-reports)).

Also set `android.ttl` so old messages are not delivered to devices that were offline for a long
time, and `android.priority` to `high` for time-sensitive messages.
