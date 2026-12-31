package com.financasquinzenal.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.Security
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Criptografia AES-256-GCM via Android Keystore para snapshots automáticos internos (MLH-16).
 * Opera em modo fail-closed (nunca grava JSON em texto puro caso a cifra ou o Keystore falhe),
 * mantendo leitura retrocompatível de snapshots legados e chave JCE efêmera apenas quando o
 * provider AndroidKeyStore não existe na JVM (testes unitários locais/Robolectric).
 */
internal object SnapshotCryptoHelper {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "norte_auto_snapshot_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val ENVELOPE_PREFIX = "ENC_V1:"
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128

    private val jvmTestKeyLock = Any()

    @Volatile
    private var jvmEphemeralTestKey: SecretKey? = null

    private fun isAndroidKeyStoreAvailable(): Boolean =
        Security.getProvider(KEYSTORE_PROVIDER) != null

    private fun getOrCreateJvmTestKey(): SecretKey {
        jvmEphemeralTestKey?.let { return it }
        return synchronized(jvmTestKeyLock) {
            jvmEphemeralTestKey ?: KeyGenerator.getInstance("AES").apply {
                init(256)
            }.generateKey().also { created ->
                jvmEphemeralTestKey = created
            }
        }
    }

    private fun getOrCreateKey(): SecretKey? {
        if (!isAndroidKeyStoreAvailable()) {
            return runCatching { getOrCreateJvmTestKey() }.getOrNull()
        }
        return runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
                val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                keyGen.init(spec)
                keyGen.generateKey()
            }
        }.getOrNull()
    }

    /**
     * Criptografa o snapshot com AES-256-GCM. Lança [GeneralSecurityException] se não for possível
     * criptografar, impedindo fallback silencioso em texto puro no armazenamento interno.
     */
    fun encryptRequired(plainJson: String): String {
        val key = getOrCreateKey()
            ?: throw GeneralSecurityException("Chave AES indisponível no Keystore para proteger o snapshot.")
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            if (iv == null || iv.size != GCM_IV_LENGTH) {
                throw GeneralSecurityException("IV GCM inválido gerado pelo provedor criptográfico.")
            }
            val ciphertext = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
            ENVELOPE_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (err: GeneralSecurityException) {
            throw err
        } catch (err: Throwable) {
            throw GeneralSecurityException("Falha ao criptografar snapshot automático.", err)
        }
    }

    fun decryptIfNeeded(rawContent: String): String? {
        if (!rawContent.startsWith(ENVELOPE_PREFIX)) {
            return rawContent
        }
        val key = getOrCreateKey() ?: return null
        return runCatching {
            val combined = Base64.decode(rawContent.removePrefix(ENVELOPE_PREFIX), Base64.NO_WRAP)
            if (combined.size <= GCM_IV_LENGTH) return null
            val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
            val ciphertext = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }
}
