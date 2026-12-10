# Push Notifications: Targeting

Part of [Push Notifications](../PushNotifications.md).

Messages are targeted with [FCM topics](https://firebase.google.com/docs/cloud-messaging/android/topic-messaging).
Each installation subscribes itself to a few topics. The sender picks one topic, or combines
topics with a condition. OONI never learns which devices are subscribed.

* [Topics](#topics)
* [How the app picks its topics](#how-the-app-picks-its-topics)
* [Example devices](#example-devices)
* [Single topic samples](#single-topic-samples)
* [Condition syntax](#condition-syntax)
* [Condition samples](#condition-samples)
* [Complete message samples](#complete-message-samples)
* [Limits and caveats](#limits-and-caveats)

## Topics

| Topic               | Who is subscribed                                                                    |
|---------------------|--------------------------------------------------------------------------------------|
| `all`               | Every installation with push notifications enabled.                                  |
| `platform_android`  | Android installations (`platform_ios` is reserved for iOS).                          |
| `cc_<CC>`           | Country of the last measured network, ISO 3166-1 alpha-2, upper case. For example `cc_IT`. |
| `lang_<lang>`       | Primary subtag of the app language, lower case. For example `lang_pt` for `pt-BR`.   |

## How the app picks its topics

```mermaid
flowchart TD
    A["Push notifications enabled?"] -->|no| Z["No topics.<br/>Token deleted."]
    A -->|yes| B["all"]
    B --> C["platform_android"]
    C --> D{"Last measured network<br/>has a country code?"}
    D -->|"no, or ZZ / XX"| F
    D -->|"yes, for example IT"| E["cc_IT"]
    E --> F{"App language"}
    F -->|"language setting, or system locale<br/>for example pt-BR"| G["lang_pt"]
```

* The country is the `country_code` of the **latest measured network**. A new install has no
  country topic until it runs its first test. When a later test runs from another country (for
  example over a VPN), the app moves to the new country topic.
* The language comes from the in-app language setting. If the setting is not set, it comes from
  the system locale. Only the primary subtag is used, so `pt-BR` and `pt-PT` both give `lang_pt`.
* When the country or language changes, the app subscribes to the new topic and then
  unsubscribes from the old one.

## Example devices

The samples below use these devices:

| Device | Network country | App language | Topics                                                 |
|--------|-----------------|--------------|--------------------------------------------------------|
| A      | Italy           | `it`         | `all`, `platform_android`, `cc_IT`, `lang_it`          |
| B      | Italy           | `en`         | `all`, `platform_android`, `cc_IT`, `lang_en`          |
| C      | Iran            | `fa`         | `all`, `platform_android`, `cc_IR`, `lang_fa`          |
| D      | Iran            | `en`         | `all`, `platform_android`, `cc_IR`, `lang_en`          |
| E      | Brazil          | `pt-BR`      | `all`, `platform_android`, `cc_BR`, `lang_pt`          |
| F      | not measured yet| `es`         | `all`, `platform_android`, `lang_es`                   |

```mermaid
flowchart LR
    subgraph Topics
        all(["all"])
        cc_IT(["cc_IT"])
        cc_IR(["cc_IR"])
        cc_BR(["cc_BR"])
        lang_it(["lang_it"])
        lang_en(["lang_en"])
        lang_fa(["lang_fa"])
        lang_pt(["lang_pt"])
        lang_es(["lang_es"])
    end
    A["Device A"] --- all & cc_IT & lang_it
    B["Device B"] --- all & cc_IT & lang_en
    C["Device C"] --- all & cc_IR & lang_fa
    D["Device D"] --- all & cc_IR & lang_en
    E["Device E"] --- all & cc_BR & lang_pt
    F["Device F"] --- all & lang_es
```

`platform_android` is left out of the diagram. Every device above has it.

## Single topic samples

Use `"topic"` when one topic is enough. The topic name has no quotes or `/topics/` prefix.

| Goal                                   | Target                         | Receives        |
|----------------------------------------|--------------------------------|-----------------|
| Everyone                               | `"topic": "all"`               | A B C D E F     |
| Android only                           | `"topic": "platform_android"`  | A B C D E F     |
| Everyone in Italy, any language        | `"topic": "cc_IT"`             | A B             |
| Everyone using Persian, any country    | `"topic": "lang_fa"`           | C               |
| Everyone using English, any country    | `"topic": "lang_en"`           | B D             |

## Condition syntax

Use `"condition"` to combine topics. A condition:

* refers to a topic as `'<topic>' in topics`, with single quotes;
* supports `&&` (and), `||` (or), `!` (not) and parentheses;
* can use **at most five topics**.

`&&` binds tighter than `||`, but always add parentheses when you mix them, to keep conditions
readable.

How FCM evaluates `('cc_IR' in topics || 'cc_AF' in topics) && 'lang_fa' in topics` for each
device:

```mermaid
flowchart TD
    S["Device"] --> Q1{"Subscribed to cc_IR<br/>or cc_AF?"}
    Q1 -->|no| N["Not delivered"]
    Q1 -->|yes| Q2{"Subscribed to lang_fa?"}
    Q2 -->|no| N
    Q2 -->|yes| Y["Delivered"]
```

## Condition samples

| Goal                                                         | Condition                                                                 | Receives |
|--------------------------------------------------------------|---------------------------------------------------------------------------|----------|
| Iran, in Persian                                             | `'cc_IR' in topics && 'lang_fa' in topics`                                | C        |
| Iran, everyone who does **not** use Persian (send in English)| `'cc_IR' in topics && !('lang_fa' in topics)`                             | D        |
| Italy or Iran                                                | `'cc_IT' in topics \|\| 'cc_IR' in topics`                                | A B C D  |
| English speakers in Italy or Iran                            | `('cc_IT' in topics \|\| 'cc_IR' in topics) && 'lang_en' in topics`        | B D      |
| Persian speakers in Iran or Afghanistan                      | `('cc_IR' in topics \|\| 'cc_AF' in topics) && 'lang_fa' in topics`        | C        |
| Portuguese speakers outside Brazil                           | `'lang_pt' in topics && !('cc_BR' in topics)`                             | —        |
| Everyone except Italy                                        | `'all' in topics && !('cc_IT' in topics)`                                 | C D E F  |
| Devices without a known country yet                          | Not possible: conditions cannot test that a device has *no* `cc_` topic.  | —        |
| Android, in Spanish                                          | `'platform_android' in topics && 'lang_es' in topics`                     | F        |

Splitting one campaign across languages: send one message per language, and one fallback in
English for everyone else in the country.

```mermaid
flowchart LR
    M["Campaign for Iran"] --> P["Message in Persian<br/>'cc_IR' in topics && 'lang_fa' in topics"]
    M --> E["Message in English<br/>'cc_IR' in topics && !('lang_fa' in topics)"]
    P --> C["Device C"]
    E --> D["Device D"]
```

Every device in Iran gets exactly one message, in the best language available.

For a few languages, one message with translations is simpler: send it to `cc_IR` with
`title_intl` and `body_intl` next to the English `title` and `body`. See
[Translations](MessageFormat.md#translations). Use separate messages per language when the
translations do not fit in the 4096 byte limit.

## Complete message samples

Iran, in Persian:

```json
{
  "message": {
    "condition": "'cc_IR' in topics && 'lang_fa' in topics",
    "fcm_options": { "analytics_label": "2026-12-ir" },
    "android": { "priority": "high", "ttl": "86400s" },
    "data": {
      "schema": "1",
      "id": "2026-12-ir-fa-001",
      "title": "<Persian title>",
      "body": "<Persian body>",
      "action": "add_descriptor",
      "target": "10002"
    }
  }
}
```

Iran, fallback in English for everyone who does not use Persian:

```json
{
  "message": {
    "condition": "'cc_IR' in topics && !('lang_fa' in topics)",
    "fcm_options": { "analytics_label": "2026-12-ir" },
    "android": { "priority": "high", "ttl": "86400s" },
    "data": {
      "schema": "1",
      "id": "2026-12-ir-en-001",
      "title": "Help test a website in Iran",
      "body": "Reports say this site is blocked. Tap to test it.",
      "action": "add_descriptor",
      "target": "10002"
    }
  }
}
```

Several countries, one language:

```json
{
  "message": {
    "condition": "('cc_DE' in topics || 'cc_AT' in topics || 'cc_CH' in topics) && 'lang_de' in topics",
    "fcm_options": { "analytics_label": "2026-12-dach-de" },
    "android": { "priority": "normal", "ttl": "259200s" },
    "data": {
      "schema": "1",
      "id": "2026-12-dach-de-001",
      "title": "Neuer OONI-Bericht",
      "body": "Lies unsere neuesten Ergebnisse.",
      "action": "open_url",
      "target": "https://ooni.org/reports/"
    }
  }
}
```

The condition above uses four topics. Adding a fifth country is allowed, a sixth is not. Send two
messages instead, and use different `id` values.

When a condition is escaped inside a shell string, keep the single quotes inside the JSON. Write
the message in a file and send it with `-d @message.json`, as in
[Sending Messages](SendingMessages.md#sending-with-the-fcm-api).

## Limits and caveats

* **Five topics per condition.** Split larger audiences into several messages.
* **One message per device.** A device that matches a condition gets the message once, even if
  it matches several parts of it.
* **New subscriptions take time.** A device that just subscribed can take a few minutes to
  receive topic messages.
* **Country is approximate.** It is the country of the last tested network, not the user's
  location or nationality. VPN users can be in an unexpected country topic.
* **Topics are not secret.** Any app instance can subscribe to any topic name. Do not use topics
  for private or test-only messages. For tests, send to a single device token (see
  [Sending Messages](SendingMessages.md#single-test-device)).
* **Uninstalled or opted-out devices** are dropped from topics by FCM. No clean-up is needed on
  the sender side.
