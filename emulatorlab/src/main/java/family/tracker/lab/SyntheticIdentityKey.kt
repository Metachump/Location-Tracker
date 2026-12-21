package family.tracker.lab

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import family.tracker.core.IdentityPresentation
import java.security.AlgorithmParameters
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale

/**
 * Lab-only Android Keystore adapter. No provider, transport, permissions or consent changes.
 * Enrollment creates a fresh scoped alias explicitly; reopening never creates or rotates a key.
 */
internal class SyntheticIdentityKey private constructor(
    private val alias: String,
    val publicKey: String,
    val fingerprint: String,
) : IdentityPresentation.Signer {
    override fun sign(message: ByteArray): ByteArray = guarded {
        synchronized(lock) {
            require(message.size in 1..4096)
            val bytes = message.clone()
            val entry = checkedEntry(alias)
            check(encode(entry.certificate.publicKey.encoded) == publicKey)
            check(hash(entry.certificate.publicKey.encoded) == fingerprint)
            val signature = Signature.getInstance("SHA256withECDSA").run {
                initSign(entry.privateKey)
                update(bytes)
                sign()
            }
            check(Signature.getInstance("SHA256withECDSA").run {
                initVerify(entry.certificate.publicKey)
                update(bytes)
                verify(signature)
            })
            signature
        }
    }

    companion object {
        private const val STORE = "AndroidKeyStore"
        private val lock = Any()

        internal fun aliasFor(run: String, role: IdentityPresentation.Role): String {
            require(run.matches(Regex("[a-f0-9]{32}")))
            return "family.tracker.lab.identity.v1.$run.${role.name.lowercase(Locale.ROOT)}"
        }

        // The fictional operator has a distinct alias namespace and is never the device key.
        internal fun authorityAliasFor(run: String, role: IdentityPresentation.Role): String {
            require(run.matches(Regex("[a-f0-9]{32}")))
            return "family.tracker.lab.fixture-authority.v1.$run.${role.name.lowercase(Locale.ROOT)}"
        }

        fun createForEnrollment(run: String, role: IdentityPresentation.Role): SyntheticIdentityKey =
            create(aliasFor(run, role))

        internal fun createFixtureAuthority(run: String, role: IdentityPresentation.Role): SyntheticIdentityKey =
            create(authorityAliasFor(run, role))

        private fun create(alias: String): SyntheticIdentityKey = guarded {
            synchronized(lock) {
                check(!keyStore().containsAlias(alias))
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, STORE).apply {
                    initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build())
                    generateKeyPair()
                }
                // Leave any partially created alias in place on failure. Never silently reset.
                fromEntry(alias, checkedEntry(alias))
            }
        }

        fun openExisting(run: String, role: IdentityPresentation.Role, expectedFingerprint: String):
            SyntheticIdentityKey = guarded {
                synchronized(lock) {
                    require(expectedFingerprint.matches(Regex("[A-Za-z0-9_-]{43}")))
                    val alias = aliasFor(run, role)
                    fromEntry(alias, checkedEntry(alias)).also {
                        check(it.fingerprint == expectedFingerprint)
                    }
                }
            }

        // Trust is rooted in the independently selected local fixture authority alias,
        // not public keys from a receipt; this is deliberately not real operator provisioning.
        internal fun openFixtureAuthority(run: String, role: IdentityPresentation.Role): SyntheticIdentityKey =
            guarded {
                synchronized(lock) {
                    val alias = authorityAliasFor(run, role)
                    fromEntry(alias, checkedEntry(alias))
                }
            }

        private fun keyStore(): KeyStore = KeyStore.getInstance(STORE).apply { load(null) }

        private fun checkedEntry(alias: String): KeyStore.PrivateKeyEntry {
            val entry = checkNotNull(keyStore().getEntry(alias, null) as? KeyStore.PrivateKeyEntry)
            val key = entry.privateKey
            check(key.encoded == null && key.format == null)
            val info = KeyFactory.getInstance(KeyProperties.KEY_ALGORITHM_EC, STORE)
                .getKeySpec(key, KeyInfo::class.java)
            check(info.keystoreAlias == alias && info.origin == KeyProperties.ORIGIN_GENERATED)
            check(info.keySize == 256 && info.purposes == KeyProperties.PURPOSE_SIGN)
            check(info.digests.toSet() == setOf(KeyProperties.DIGEST_SHA256))
            val der = entry.certificate.publicKey.encoded
            val canonical = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(der)) as ECPublicKey
            check(canonical.encoded.contentEquals(der))
            val expected = AlgorithmParameters.getInstance("EC").run {
                init(ECGenParameterSpec("secp256r1"))
                getParameterSpec(ECParameterSpec::class.java)
            }
            val actual = canonical.params
            check(actual.curve == expected.curve && actual.generator == expected.generator &&
                actual.order == expected.order && actual.cofactor == expected.cofactor)
            return entry
        }

        private fun fromEntry(alias: String, entry: KeyStore.PrivateKeyEntry): SyntheticIdentityKey {
            val der = entry.certificate.publicKey.encoded
            return SyntheticIdentityKey(alias, encode(der), hash(der))
        }

        private fun encode(bytes: ByteArray): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        private fun hash(bytes: ByteArray): String =
            encode(MessageDigest.getInstance("SHA-256").digest(bytes))

        // Do not expose provider exception messages, aliases or key material in diagnostics.
        private inline fun <T> guarded(action: () -> T): T = try {
            action()
        } catch (_: Exception) {
            throw GeneralSecurityException("Synthetic identity key rejected")
        }
    }
}
