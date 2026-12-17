package org.ooni.probe.push

import android.app.Application
import org.ooni.probe.shared.push.PushNotifications

/**
 * OONI Probe "full" flavor: push notifications through Firebase Cloud Messaging.
 * The no-op version for other builds lives in src/pushNoop.
 */
internal fun buildPushNotifications(app: Application): PushNotifications = FcmPushNotifications(app)
