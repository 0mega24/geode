package dev.omega24.geode.together

import com.google.crypto.tink.Aead
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.Key
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.PublicKeySign
import com.google.crypto.tink.PublicKeyVerify
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkJsonProtoKeysetFormat
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.AesGcmParameters
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HpkePrivateKey
import com.google.crypto.tink.hybrid.HpkePublicKey
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.signature.Ed25519Parameters
import com.google.crypto.tink.signature.Ed25519PrivateKey
import com.google.crypto.tink.signature.Ed25519PublicKey
import com.google.crypto.tink.signature.SignatureConfig
import com.google.crypto.tink.util.Bytes
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID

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
            require(isSigned(key, said(account, card.pc, card.signs), proof.signature)) {
                "the chat key did not sign this PC"
            }
            PcCard(account, card.pc, card.signs)
        }
    }
}

private fun <T : Any> KeysetHandle.tool(kind: Class<T>): T = getPrimitive(RegistryConfiguration.get(), kind)

/** What was in a seal, and the key that signed it. */
class Unsealed(val signs: String, val body: String)

/** The keys of a goal, which all who are in it have. The newest seals, and the old ones open what was said before. */
class GoalKeys private constructor(private val all: KeysetHandle) {
    constructor() : this(fresh(KeysetHandle.newBuilder()))

    private val aead get() = all.tool(Aead::class.java)

    fun next(): GoalKeys = known {
        GoalKeys(fresh(KeysetHandle.newBuilder(all).apply { while (size() >= MOST) deleteAt(0) }))
    }

    fun text(): String = known {
        TinkProtoKeysetFormat.serializeKeyset(all, InsecureSecretKeyAccess.get(), RegistryConfiguration.get())
    }.text()

    fun lock(open: ByteArray, what: String): ByteArray = aead.encrypt(open, what.toByteArray())

    fun unlock(locked: ByteArray, what: String): ByteArray = aead.decrypt(locked, what.toByteArray())

    companion object {
        private const val MOST = 16
        private val KIND = AesGcmParameters
            .builder()
            .setKeySizeBytes(32)
            .setIvSizeBytes(12)
            .setTagSizeBytes(16)
            .setVariant(AesGcmParameters.Variant.RegistryConfiguration.get())
            .build()

        init {
            AeadConfig.register()
        }

        private fun fresh(keys: KeysetHandle.Builder) = keys
            .addEntry(KeysetHandle.generateEntryFromParameters(KIND).withRandomId().makePrimary())
            .build()

        /** Somebody else wrote it, so it may hold keys of any kind. */
        fun read(text: String): GoalKeys = known {
            val all =
                TinkProtoKeysetFormat
                    .parseKeyset(text.bytes(), InsecureSecretKeyAccess.get(), RegistryConfiguration.get())
            val isGood = all.size() <= MOST && (0..<all.size()).all { all.getAt(it).key.parameters == KIND }
            require(isGood) { "bad keys of a goal" }
            GoalKeys(all)
        }
    }
}

/**
 * The keys of this PC. The private halves never leave it, so a new PC has new ones. What it seals is signed first and then
 * locked, and it opens only as what it was sealed for. All of it is done by Tink, and for one PC alone as RFC 9180 says.
 */
class PcKeys private constructor(private val locks: KeysetHandle, private val signs: KeysetHandle) {
    constructor() : this(
        KeysetHandle.generateNew(LOCKS, RegistryConfiguration.get()),
        KeysetHandle.generateNew(SIGNS, RegistryConfiguration.get()),
    )

    constructor(saved: JsonElement) : this(read(saved, "locks"), read(saved, "signs"))

    val pc = (locks.primary.key as HpkePrivateKey)
        .publicKey.publicKeyBytes
        .toByteArray()
        .text()
    private val signer = (signs.primary.key as Ed25519PrivateKey).publicKey.publicKeyBytes.toByteArray()

    fun save(): JsonElement = JsonObject().apply {
        for ((name, keys) in listOf("locks" to locks, "signs" to signs)) {
            val text =
                TinkJsonProtoKeysetFormat
                    .serializeKeyset(keys, RegistryConfiguration.get(), InsecureSecretKeyAccess.get())
            add(name, JsonParser.parseString(text))
        }
    }

    /** Null while Mojang gives no chat key. */
    fun card(account: String, chat: ChatKey) = PcCard.write(account, pc, signer.text(), chat)

    fun seal(body: String, what: String, keys: GoalKeys): String = known { keys.lock(signed(body, what), what).text() }

    /** For one PC alone. */
    fun sealFor(pc: String, body: String, what: String): String = known {
        val theirs = alone(HpkePublicKey.create(LOCKS, Bytes.copyFrom(pc.bytes()), null))
        theirs
            .tool(HybridEncrypt::class.java)
            .encrypt(signed(body, what), what.toByteArray())
            .text()
    }

    fun openMine(text: String, what: String): Unsealed = known { unsigned(unlock(text, what), what) }

    /** Only the lock: what was in it may be of anybody. */
    fun unlock(text: String, what: String): ByteArray = known {
        locks
            .tool(HybridDecrypt::class.java)
            .decrypt(text.bytes(), what.toByteArray())
    }

    private fun signed(body: String, what: String): ByteArray {
        val signature = signs
            .tool(PublicKeySign::class.java)
            .sign(said(what, body))
        return signer + signature + body.toByteArray()
    }

    companion object {
        private const val PUBLIC = 32
        private const val SIGNATURE = 64
        private val LOCKS = HpkeParameters
            .builder()
            .setVariant(HpkeParameters.Variant.NO_PREFIX)
            .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
            .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
            .setAeadId(HpkeParameters.AeadId.AES_256_GCM)
            .build()
        private val SIGNS = Ed25519Parameters.create(Ed25519Parameters.Variant.NO_PREFIX)

        init {
            HybridConfig.register()
            SignatureConfig.register()
        }

        /** Opens what [seal] made with one of the [keys]. */
        fun open(text: String, what: String, keys: GoalKeys): Unsealed =
            known { unsigned(keys.unlock(text.bytes(), what), what) }

        private fun said(what: String, body: String) = "geode\n$what\n$body".toByteArray()

        private fun unsigned(all: ByteArray, what: String): Unsealed {
            require(all.size >= PUBLIC + SIGNATURE) { "a seal is too short" }
            val signer = all.copyOf(PUBLIC)
            val body = all.decodeToString(PUBLIC + SIGNATURE)
            alone(Ed25519PublicKey.create(Bytes.copyFrom(signer)))
                .tool(PublicKeyVerify::class.java)
                .verify(all.copyOfRange(PUBLIC, PUBLIC + SIGNATURE), said(what, body))
            return Unsealed(signer.text(), body)
        }

        private fun alone(key: Key) =
            KeysetHandle.newBuilder().addEntry(KeysetHandle.importKey(key).withRandomId().makePrimary()).build()

        private fun read(saved: JsonElement, name: String) =
            TinkJsonProtoKeysetFormat
                .parseKeyset("${saved.asJsonObject[name]}", RegistryConfiguration.get(), InsecureSecretKeyAccess.get())
    }
}

private fun <T> known(open: () -> T): T = try {
    open()
} catch (e: GeneralSecurityException) {
    throw IllegalArgumentException("a seal does not open", e)
}

private fun isSigned(by: PublicKey, text: ByteArray, signature: ByteArray) =
    Signature.getInstance("SHA256withRSA").run {
        initVerify(by)
        update(text)
        verify(signature)
    }

fun ByteArray.text(): String = Base64.getEncoder().encodeToString(this)

fun String.bytes(): ByteArray = Base64.getDecoder().decode(this)
