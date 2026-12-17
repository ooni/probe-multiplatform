package org.ooni.probe.push

import android.app.Application
import org.ooni.probe.shared.push.NoPushNotifications
import org.ooni.probe.shared.push.PushNotifications

/**
 * Builds without Firebase Cloud Messaging (fdroid, xperimental, and News Media Scan).
 * The FCM implementation lives in src/fullOoni.
 */
@Suppress("UNUSED_PARAMETER")
internal fun buildPushNotifications(app: Application): PushNotifications = NoPushNotifications
