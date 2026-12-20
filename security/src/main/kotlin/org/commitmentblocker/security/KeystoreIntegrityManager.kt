package org.commitmentblocker.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.commitmentblocker.commitment.Commitment
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton

interface IntegritySigner {
    fun sign(payload: String): String
    fun verify(payload: String, signature: String): Boolean
}

/**
 * Hardware-backed (where available) Android Keystore HMAC-SHA256 signer
 * for verifying the integrity of persisted commitment records.
 *
 * If persisted commitment data is tampered with or corrupted, verification
 * returns false so the enforcement engine fails closed rather than silently unlocking.
 */
@Singleton
class KeystoreIntegrityManager @Inject constructor() : IntegritySigner {

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
        ).build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    override fun sign(payload: String): String {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(getOrCreateKey())
        val bytes = mac.doFinal(payload.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    override fun verify(payload: String, signature: String): Boolean {
        if (signature.isBlank()) return false
        return try {
            val expected = sign(payload)
            MessageDigest.isEqual(
                expected.toByteArray(Charsets.UTF_8),
                signature.toByteArray(Charsets.UTF_8)
            )
        } catch (_: Exception) {
            false
        }
    }

    fun signCommitment(commitment: Commitment): Commitment =
        commitment.copy(integrityHmac = sign(commitment.canonicalPayloadForIntegrity()))

    fun verifyCommitment(commitment: Commitment): Boolean =
        verify(commitment.canonicalPayloadForIntegrity(), commitment.integrityHmac)

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "org.commitmentblocker.integrity.hmac.v1"
        private const val HMAC_ALGORITHM = "HmacSHA256"
    }
}
