package dev.omega24.geode.together

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KDF
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.HKDFParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A signature with a chat key. [mojangs] says that [key] belonged to the account [until] then, in milliseconds since 1970. */
class Proof(val until: Long, val key: ByteArray, val mojangs: ByteArray, val signature: ByteArray)

/**
 * The chat key that Mojang gives each player says whose the key of a PC is, as our server could name its own.
 * [sign] gives null when there is none now, and may take a while. [isMojangs] checks a signature of Mojang.
 */
class ChatKey(val sign: (ByteArray) -> Proof?, val isMojangs: (ByteArray, ByteArray) -> Boolean)

/** What a player says of a PC: [pc] is the key for what only it can open, [signs] the one for what it says. */
class CardText(val pc: String, val signs: String, val proof: Proof)

/** A PC that is the one of the player [account] for sure. */
class PcCard private constructor(val account: String, val pc: String, val signs: String) {
    companion object {
        private fun said(
            account: String,
            pc: String,
            signs: String,
        ) = listOf("geode pc", account, pc, signs).joinToString("\n").toByteArray()

        fun write(account: String, pc: String, signs: String, chat: ChatKey) =
            chat.sign(said(account, pc, signs))?.let { CardText(pc, signs, it) }

        /**
         * Throws for one that the chat key of [account] did not sign. That key is no longer used after a day or two, but it
         * stays true that it was theirs, so a player who is away for a month can still be invited.
         */
        fun check(account: String, card: CardText, chat: ChatKey): PcCard = known {
            val proof = card.proof
            val id = UUID.fromString(account)
            val theirs = ByteBuffer
                .allocate(Long.SIZE_BYTES * 3 + proof.key.size)
                .putLong(id.mostSignificantBits)
                .putLong(id.leastSignificantBits)
                .putLong(proof.until)
                .put(proof.key)
                .array()
            val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(proof.key))
            require(chat.isMojangs(theirs, proof.mojangs)) { "Mojang did not sign this chat key" }
            require(isSigned("SHA256withRSA", key, said(account, card.pc, card.signs), proof.signature)) {
                "the chat key did not sign this PC"
            }
            PcCard(account, card.pc, card.signs)
        }
    }
}

/** What was in a seal, and the key that signed it. */
class Unsealed(val signs: String, val body: String)

/**
 * The keys of this PC. The private halves never leave it, so a new PC has new ones. What it seals is signed first and then
 * locked, and it opens only as what it was sealed for.
 */
class PcKeys private constructor(private val locks: KeyPair, private val signs: KeyPair) {
    constructor() : this(pair(X), pair(ED))

    constructor(saved: JsonElement) : this(read(saved, "locks", X), read(saved, "signs", ED))

    val pc = locks.public.encoded.text()

    fun save(): JsonElement = JsonObject().apply {
        for ((name, pair) in listOf("locks" to locks, "signs" to signs)) {
            addProperty(name, pair.public.encoded.text())
            addProperty("$name private", pair.private.encoded.text())
        }
    }

    /** Null while Mojang gives no chat key. */
    fun card(account: String, chat: ChatKey) = PcCard.write(account, pc, signs.public.encoded.text(), chat)

    fun seal(body: String, what: String, key: SecretKey) = (key.name() + lock(signed(body, what), what, key)).text()

    /** For one PC alone. */
    fun sealFor(pc: String, body: String, what: String): String = known {
        val once = pair(X)
        val from = once.public.encoded
        (from + lock(signed(body, what), what, agreed(once.private, public(X, pc.bytes()), from + pc.bytes()))).text()
    }

    fun openMine(text: String, what: String): Unsealed = known {
        val all = text.bytes()
        val from = all.copyOf(PUBLIC)
        val key = agreed(locks.private, public(X, from), from + locks.public.encoded)
        unsigned(unlock(all.drop(PUBLIC), what, key), what)
    }

    private fun signed(body: String, what: String): ByteArray {
        val signature = Signature.getInstance(ED).run {
            initSign(signs.private)
            update(said(what, body))
            sign()
        }
        return signs.public.encoded + signature + body.toByteArray()
    }

    companion object {
        private const val X = "X25519"
        private const val ED = "Ed25519"
        private const val PUBLIC = 44
        private const val SIGNATURE = 64
        private const val NONCE = 12
        private const val TAG_BITS = 128
        private const val KEY = 32
        private const val NAME = 8
        private val random = SecureRandom()

        /** A key for all who are in a goal. */
        fun goalKey(): SecretKey = goalKey(ByteArray(KEY).also(random::nextBytes))

        fun goalKey(bytes: ByteArray): SecretKey {
            require(bytes.size == KEY) { "bad key of a goal" }
            return SecretKeySpec(bytes, "AES")
        }

        /** Opens what [seal] made with one of the [keys]. */
        fun open(text: String, what: String, keys: List<SecretKey>): Unsealed = known {
            val all = text.bytes()
            val name = all.copyOf(NAME)
            val key = requireNotNull(keys.find { it.name().contentEquals(name) }) { "no key for the $what" }
            unsigned(unlock(all.drop(NAME), what, key), what)
        }

        private fun SecretKey.name() = derive(encoded, "geode name".toByteArray()).encoded.copyOf(NAME)

        private fun said(what: String, body: String) = "geode\n$what\n$body".toByteArray()

        private fun unsigned(all: ByteArray, what: String): Unsealed {
            val signs = all.copyOf(PUBLIC)
            val body = all.drop(PUBLIC + SIGNATURE).decodeToString()
            val signature = all.copyOfRange(PUBLIC, PUBLIC + SIGNATURE)
            require(isSigned(ED, public(ED, signs), said(what, body), signature)) { "a wrong signature" }
            return Unsealed(signs.text(), body)
        }

        private fun lock(open: ByteArray, what: String, key: SecretKey): ByteArray {
            val nonce = ByteArray(NONCE).also(random::nextBytes)
            return nonce + cipher(Cipher.ENCRYPT_MODE, key, nonce, what).doFinal(open)
        }

        private fun unlock(locked: ByteArray, what: String, key: SecretKey) =
            cipher(Cipher.DECRYPT_MODE, key, locked.copyOf(NONCE), what).doFinal(locked.drop(NONCE))

        private fun cipher(mode: Int, key: SecretKey, nonce: ByteArray, what: String) =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, key, GCMParameterSpec(TAG_BITS, nonce))
                updateAAD(what.toByteArray())
            }

        private fun agreed(mine: PrivateKey, theirs: PublicKey, both: ByteArray): SecretKey {
            val secret = KeyAgreement.getInstance(X).run {
                init(mine)
                doPhase(theirs, true)
                generateSecret()
            }
            return derive(secret, "geode ring".toByteArray() + both)
        }

        private fun derive(from: ByteArray, use: ByteArray) = KDF
            .getInstance("HKDF-SHA256")
            .deriveKey("AES", HKDFParameterSpec.ofExtract().addIKM(from).thenExpand(use, KEY))

        private fun pair(kind: String) = KeyPairGenerator.getInstance(kind).generateKeyPair()

        private fun public(kind: String, bytes: ByteArray) =
            KeyFactory.getInstance(kind).generatePublic(X509EncodedKeySpec(bytes))

        private fun read(saved: JsonElement, name: String, kind: String): KeyPair {
            val file = saved.asJsonObject
            val private = PKCS8EncodedKeySpec(file["$name private"].asString.bytes())
            return KeyPair(
                public(kind, file[name].asString.bytes()),
                KeyFactory.getInstance(kind).generatePrivate(private),
            )
        }

        private fun ByteArray.drop(size: Int): ByteArray {
            require(this.size >= size) { "a seal is too short" }
            return copyOfRange(size, this.size)
        }
    }
}

private fun <T> known(open: () -> T): T = try {
    open()
} catch (e: GeneralSecurityException) {
    throw IllegalArgumentException("a seal does not open", e)
}

private fun isSigned(how: String, by: PublicKey, text: ByteArray, signature: ByteArray) =
    Signature.getInstance(how).run {
        initVerify(by)
        update(text)
        verify(signature)
    }

fun ByteArray.text(): String = Base64.getEncoder().encodeToString(this)

fun String.bytes(): ByteArray = Base64.getDecoder().decode(this)
