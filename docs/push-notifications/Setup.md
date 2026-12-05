# Push Notifications: Setup and Build Configuration

Part of [Push Notifications](../PushNotifications.md).

* [Google Cloud and Firebase setup (Cloud Shell)](#google-cloud-and-firebase-setup-cloud-shell)
* [Build configuration](#build-configuration)

Overview of what gets created and where each value ends up:

```mermaid
flowchart LR
    subgraph GCP["Google Cloud project"]
        API["Enabled APIs<br/>fcm, firebaseinstallations, iamcredentials"]
        SA["Service account<br/>ooni-push-sender<br/>role: FCM API Admin"]
        KEY["Android API key<br/>restricted"]
    end
    subgraph FB["Firebase"]
        REL["Android app<br/>org.openobservatory.ooniprobe"]
        DBG["Android app<br/>org.openobservatory.ooniprobe.dev"]
    end
    subgraph Build["Build values"]
        V1["firebaseApiKey"]
        V2["firebaseProjectId<br/>firebaseSenderId"]
        V3["firebaseAppId"]
        V4["firebaseAppIdDebug"]
    end
    KEY --> V1
    GCP --> V2
    REL --> V3
    DBG --> V4
    V1 & V2 & V3 & V4 --> L["~/.gradle/gradle.properties<br/>local builds"]
    V1 & V2 & V3 --> CI["GitHub secrets<br/>release builds"]
    SA --> S["Senders<br/>impersonation, no key file"]
```

## Google Cloud and Firebase setup (Cloud Shell)

Open [Cloud Shell](https://shell.cloud.google.com/) with an account that is an owner of the
Google Cloud project (or that can create projects). Cloud Shell already has `gcloud` and the
`firebase` CLI installed. If `firebase` is missing, run `npm install -g firebase-tools`.

### Select or create the project

```sh
export PROJECT_ID=ooni-probe-push        # change to the real project id

# Only if the project does not exist yet
gcloud projects create "$PROJECT_ID" --name="OONI Probe"

gcloud config set project "$PROJECT_ID"
```

### Enable the APIs

```sh
gcloud services enable \
  firebase.googleapis.com \
  fcm.googleapis.com \
  firebaseinstallations.googleapis.com \
  iamcredentials.googleapis.com \
  apikeys.googleapis.com
```

### Create the sender service account

The service account sends messages. It only needs the *Firebase Cloud Messaging API Admin* role.

```sh
export SA_NAME=ooni-push-sender
export SA_EMAIL="$SA_NAME@$PROJECT_ID.iam.gserviceaccount.com"

gcloud iam service-accounts create "$SA_NAME" \
  --display-name="OONI push notification sender"

gcloud projects add-iam-policy-binding "$PROJECT_ID" \
  --member="serviceAccount:$SA_EMAIL" \
  --role="roles/firebasecloudmessaging.admin"
```

Let the people who send messages act as the service account (impersonation). This avoids
downloading a key file:

```sh
gcloud iam service-accounts add-iam-policy-binding "$SA_EMAIL" \
  --member="user:$(gcloud config get-value account)" \
  --role="roles/iam.serviceAccountTokenCreator"
```

Repeat the last command for each person who sends messages (`--member="user:name@example.org"`)
or use a Google group (`--member="group:..."`).

Check that it works. IAM changes can take up to about 7 minutes to apply, so a
`PERMISSION_DENIED` right after adding the binding is expected. Wait and retry:

```sh
gcloud auth print-access-token --impersonate-service-account="$SA_EMAIL"
```

> **Key file for a back-end sender.** Prefer impersonation or workload identity federation. If a
> server outside Google Cloud must send messages and has no other option, create a key with
> `gcloud iam service-accounts keys create sender-key.json --iam-account="$SA_EMAIL"`. Store it as
> a secret, never commit it, and delete it with `gcloud iam service-accounts keys delete` when it
> is no longer used. Your organization policy may block key creation
> (`iam.disableServiceAccountKeyCreation`).

### Add Firebase and register the Android apps

```sh
firebase login --no-localhost      # only if the CLI is not logged in yet

firebase projects:addfirebase "$PROJECT_ID"

# Release build
firebase apps:create android "OONI Probe" \
  --package-name=org.openobservatory.ooniprobe --project="$PROJECT_ID"

# Debug build (applicationIdSuffix ".dev")
firebase apps:create android "OONI Probe (debug)" \
  --package-name=org.openobservatory.ooniprobe.dev --project="$PROJECT_ID"

firebase apps:list android --project="$PROJECT_ID"
```

Each Android app has its own app id (`1:<number>:android:<hash>`), so the release and debug
builds need different values.

Do not enable Google Analytics for this project. The app does not include the Analytics library.

### Get the build values

Print the config of each app (this is the content of `google-services.json`):

```sh
RELEASE_APP_ID=$(firebase apps:list android --project="$PROJECT_ID" \
  | grep ' org.openobservatory.ooniprobe ' | awk -F'│' '{print $3}' | xargs)
DEBUG_APP_ID=$(firebase apps:list android --project="$PROJECT_ID" \
  | grep 'org.openobservatory.ooniprobe.dev' | awk -F'│' '{print $3}' | xargs)

firebase apps:sdkconfig android "$RELEASE_APP_ID" --project="$PROJECT_ID" > google-services.json
```

If the `grep` lines do not match your CLI output, copy the app ids from `firebase apps:list`.

Map the JSON fields to the build values:

| Build value          | `google-services.json` field                                                     |
|----------------------|----------------------------------------------------------------------------------|
| `firebaseProjectId`  | `project_info.project_id`                                                        |
| `firebaseSenderId`   | `project_info.project_number`                                                    |
| `firebaseApiKey`     | `client[].api_key[0].current_key`                                                |
| `firebaseAppId`      | `client[].client_info.mobilesdk_app_id` where package is `org.openobservatory.ooniprobe`     |
| `firebaseAppIdDebug` | `client[].client_info.mobilesdk_app_id` where package is `org.openobservatory.ooniprobe.dev` |

```sh
J=google-services.json
jq -r '.project_info.project_id' $J
jq -r '.project_info.project_number' $J
jq -r '.client[0].api_key[0].current_key' $J
echo "$RELEASE_APP_ID"
echo "$DEBUG_APP_ID"
```

`google-services.json` is not needed after this. Do not commit it.

### Restrict the API key

The API key is included in the APK, so anyone can read it. Restrict what it can do.

```sh
gcloud services api-keys list --format="table(uid,displayName,restrictions)"
export KEY_ID=<uid of the Android key>

gcloud services api-keys update "$KEY_ID" \
  --api-target=service=firebaseinstallations.googleapis.com \
  --api-target=service=fcm.googleapis.com
```

You can also limit the key to the Android apps by package name and signing certificate SHA-1
(`--allowed-application=sha1_fingerprint=<SHA1>,package_name=<package>`, one per app and
certificate: Play app signing key, upload key, and the debug key). Test a build after each
change: a wrong restriction makes token creation fail.

## Build configuration

The `full` flavor reads five values. Each one can be a Gradle property or an environment
variable:

| Gradle property      | Environment variable    | Used by        |
|----------------------|-------------------------|----------------|
| `firebaseApiKey`     | `FIREBASE_API_KEY`      | all builds     |
| `firebaseProjectId`  | `FIREBASE_PROJECT_ID`   | all builds     |
| `firebaseSenderId`   | `FIREBASE_SENDER_ID`    | all builds     |
| `firebaseAppId`      | `FIREBASE_APP_ID`       | release builds |
| `firebaseAppIdDebug` | `FIREBASE_APP_ID_DEBUG` | debug builds   |

If any value is missing, the build still succeeds. Push notifications are then reported as
unsupported at runtime, and the setting is hidden.

### Local builds

Put the values in your user Gradle properties, `~/.gradle/gradle.properties`. Do not put them in
the project `gradle.properties` (committed) or `local.properties` (not read for these values).

```properties
firebaseApiKey=AIza...
firebaseProjectId=ooni-probe-push
firebaseSenderId=123456789012
firebaseAppId=1:123456789012:android:aaaaaaaaaaaaaaaa
firebaseAppIdDebug=1:123456789012:android:bbbbbbbbbbbbbbbb
```

Then:

```sh
./gradlew :androidApp:installFullDebug
```

### CI

Add four repository secrets. The `OONI_` prefix avoids a clash with the existing
`FIREBASE_APP_ID` secret, which holds the Firebase App Distribution app ids.

| Secret                      | Value                                     |
|-----------------------------|-------------------------------------------|
| `OONI_FIREBASE_API_KEY`     | `firebaseApiKey`                          |
| `OONI_FIREBASE_PROJECT_ID`  | `firebaseProjectId`                       |
| `OONI_FIREBASE_SENDER_ID`   | `firebaseSenderId`                        |
| `OONI_FIREBASE_APP_ID`      | `firebaseAppId` (release app)             |

The workflows pass them to Gradle as environment variables:

```yaml
env:
  FIREBASE_API_KEY: ${{ secrets.OONI_FIREBASE_API_KEY }}
  FIREBASE_PROJECT_ID: ${{ secrets.OONI_FIREBASE_PROJECT_ID }}
  FIREBASE_SENDER_ID: ${{ secrets.OONI_FIREBASE_SENDER_ID }}
  FIREBASE_APP_ID: ${{ secrets.OONI_FIREBASE_APP_ID }}
```

Where they are used:

| Workflow                              | Job / step                  | Firebase values | Why                                                        |
|---------------------------------------|-----------------------------|-----------------|------------------------------------------------------------|
| `publish_android_on_google_play.yml`  | OONI Probe *Publish*        | yes             | Google Play release.                                       |
| `validate.yml`                        | *Build Android*             | yes             | Release APK for Firebase App Distribution testers. Ignored for `dw`. Empty on fork PRs, so the feature is hidden there. |
| `publish_android_on_huawei.yml`       | *Publish to Huawei AppGallery* | **no**       | Huawei devices often lack Google Play services, so the feature stays hidden. |
| `run_android_instrumented_tests.yml`  | all                         | no              | Debug builds for tests. The feature is hidden.             |
| F-Droid and DW builds                 | —                           | no              | Firebase is not included.                                  |

### Check that other builds stay Firebase-free

CI runs this on every pull request: the *Android Push Isolation* job in `validate.yml` fails if
Firebase or Google Play libraries reach the F-Droid, xperimental or DW builds, or if
`firebase-messaging` is missing from the OONI `full` build.

To check locally, include a real flavor task in the same command, because flavor code is
selected from the Gradle task names:

```sh
# F-Droid: must print nothing
./gradlew :androidApp:preFdroidReleaseBuild :androidApp:dependencies \
  --configuration fdroidReleaseRuntimeClasspath | grep -i -E "firebase|gms|play"

# DW full: must print nothing
./gradlew -Porganization=dw :androidApp:preFullReleaseBuild :androidApp:dependencies \
  --configuration fullReleaseRuntimeClasspath | grep -i firebase
```
