package com.unis.assistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.Key
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class VoipDeviceIdentity(
    val deviceId: String,
    val deviceSecret: String
)

internal object VoipDeviceIdentityStore {
    private const val PREFS_NAME = "unis_voip_identity_v1"
    private const val DEVICE_ID_KEY = "device_id"
    private const val ENCRYPTED_SECRET_KEY = "encrypted_device_secret"
    private const val KEY_ALIAS = "unis_voip_identity_key_v1"
    private val secureRandom = SecureRandom()

    @Synchronized
    fun getOrCreate(context: Context): VoipDeviceIdentity {
        val appContext = context.applicationContext
        val preferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val deviceId = preferences.getString(DEVICE_ID_KEY, null)
        val encryptedSecret = preferences.getString(ENCRYPTED_SECRET_KEY, null)
        if (deviceId != null || encryptedSecret != null) {
            if (deviceId == null || encryptedSecret == null || !DEVICE_ID_PATTERN.matches(deviceId)) {
                throw IllegalStateException("The saved UNIS VoIP device identity is incomplete.")
            }
            val secret = decrypt(encryptedSecret)
            if (!DEVICE_SECRET_PATTERN.matches(secret)) {
                throw IllegalStateException("The saved UNIS VoIP device credential is invalid.")
            }
            return VoipDeviceIdentity(deviceId, secret)
        }

        val newIdentity = VoipDeviceIdentity(randomHex(16), randomHex(32))
        val encrypted = encrypt(newIdentity.deviceSecret)
        val saved = preferences.edit()
            .putString(DEVICE_ID_KEY, newIdentity.deviceId)
            .putString(ENCRYPTED_SECRET_KEY, encrypted)
            .commit()
        if (!saved) {
            throw IllegalStateException("Could not save the UNIS VoIP device identity.")
        }
        return newIdentity
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getSecretKey())
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        try {
            val parts = value.split(":", limit = 2)
            if (parts.size != 2) throw IllegalStateException("Stored VoIP credential is malformed.")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                getSecretKey(),
                GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP))
            )
            return String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8)
        } catch (error: Exception) {
            throw IllegalStateException("Could not decrypt the saved UNIS VoIP credential.", error)
        }
    }

    private fun getSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        val existing: Key? = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private fun randomHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }

    private val DEVICE_ID_PATTERN = Regex("^[a-f0-9]{32}$")
    private val DEVICE_SECRET_PATTERN = Regex("^[a-f0-9]{64}$")
}
