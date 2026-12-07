package org.ooni.passport

import org.ooni.engine.models.Result
import org.ooni.passport.PassportBridge.KeyValue
import org.ooni.passport.models.CredentialResponse
import org.ooni.passport.models.PassportException
import org.ooni.passport.models.PassportHttpResponse
import org.ooni.passport.models.SubmitCredentialConfig

interface PassportBridge :
    PassportGet,
    PassportAuthRegister,
    PassportAuthSubmit,
    PassportAuthMigrateCredential,
    PassportGetProbeId,
    PassportGetProtocolVersion,
    PassportPost {
    override fun get(
        url: String,
        headers: List<KeyValue>,
        query: List<KeyValue>,
        proxy: String?,
        timeout: Float?,
        userAgent: String?,
    ): Result<PassportHttpResponse, PassportException>

    override fun post(
        url: String,
        headers: List<KeyValue>,
        payload: String,
        proxy: String?,
        timeout: Float?,
        userAgent: String?,
    ): Result<PassportHttpResponse, PassportException>

    override fun userAuthRegister(
        url: String,
        headers: List<KeyValue>,
        publicParams: String,
        manifestVersion: String,
        proxy: String?,
        timeout: Float?,
        userAgent: String?,
    ): Result<CredentialResponse, PassportException>

    override fun userAuthSubmit(
        url: String,
        headers: List<KeyValue>,
        content: String,
        probeCc: String,
        probeAsn: String,
        proxy: String?,
        timeout: Float?,
        credentialConfig: SubmitCredentialConfig?,
        userAgent: String?,
    ): Result<CredentialResponse, PassportException>

    override fun userAuthMigrateCredential(
        credential: String,
        publicParams: String,
    ): Result<String, PassportException>

    override fun getProbeId(
        credentialB64: String,
        probeAsn: String,
        probeCc: String,
    ): Result<String, PassportException>

    override fun getProtocolVersion(): String

    data class KeyValue(
        val key: String,
        val value: String,
    )
}

fun interface PassportGet {
    fun get(
        url: String,
        headers: List<KeyValue>,
        query: List<KeyValue>,
        proxy: String?,
        timeout: Float?,
        userAgent: String?,
    ): Result<PassportHttpResponse, PassportException>
}

fun interface PassportPost {
    fun post(
        url: String,
        headers: List<KeyValue>,
        payload: String,
        proxy: String?,
        timeout: Float?,
        userAgent: String?,
    ): Result<PassportHttpResponse, PassportException>
}

fun interface PassportAuthRegister {
    fun userAuthRegister(
        url: String,
        headers: List<KeyValue>,
        publicParams: String,
        manifestVersion: String,
        proxy: String?,
        timeout: Float?,
        userAgent: String?,
    ): Result<CredentialResponse, PassportException>
}

fun interface PassportAuthSubmit {
    fun userAuthSubmit(
        url: String,
        headers: List<KeyValue>,
        content: String,
        probeCc: String,
        probeAsn: String,
        proxy: String?,
        timeout: Float?,
        credentialConfig: SubmitCredentialConfig?,
        userAgent: String?,
    ): Result<CredentialResponse, PassportException>
}

fun interface PassportAuthMigrateCredential {
    fun userAuthMigrateCredential(
        credential: String,
        publicParams: String,
    ): Result<String, PassportException>
}

fun interface PassportGetProbeId {
    fun getProbeId(
        credentialB64: String,
        probeAsn: String,
        probeCc: String,
    ): Result<String, PassportException>
}

fun interface PassportGetProtocolVersion {
    /**
     * Semantic version string
     */
    fun getProtocolVersion(): String
}
