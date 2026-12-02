package org.ooni.testing

import org.ooni.engine.SecureStorage

// The Kotlin/Native test binary runs on the simulator without an app host, so it has no keychain:
// every Keychain call returns errSecNotAvailable (-25291). IosSecureStorage needs an app-hosted
// (XCTest) run to be tested against the real Keychain.
internal actual fun createTestSecureStorage(): SecureStorage = InMemorySecureStorage()
