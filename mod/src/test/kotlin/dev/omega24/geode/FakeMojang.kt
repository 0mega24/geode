package dev.omega24.geode

import dev.omega24.geode.together.ChatKey
import dev.omega24.geode.together.Proof
import net.minecraft.world.entity.player.ProfilePublicKey
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.Instant
import java.util.UUID

/** Gives each account a chat key, signed as Mojang does it. */
class FakeMojang {
    private val own = pair()

    fun chatKey(account: String, until: Long = System.currentTimeMillis()): ChatKey {
        val theirs = pair()
        val id = UUID.fromString(account)
        val key = theirs.public.encoded
        val said = ByteBuffer
            .allocate(24 + key.size)
            .putLong(id.mostSignificantBits)
            .putLong(id.leastSignificantBits)
            .putLong(until)
            .put(key)
            .array()
        val mojangs = sign(own.private, said)
        return ChatKey({ Proof(until, key, mojangs, sign(theirs.private, it)) }, ::isMine)
    }

    /** What the game itself says of a chat key that it gets from another player. */
    fun gameTakes(account: String, proof: Proof) = runCatching {
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(proof.key))
        val data = ProfilePublicKey.Data(Instant.ofEpochMilli(proof.until), key, proof.mojangs)
        ProfilePublicKey.createValidated(
            { text, signature ->
                val all = ByteArrayOutputStream()
                text.update { all.writeBytes(it) }
                isMine(all.toByteArray(), signature)
            },
            UUID.fromString(account),
            data,
        )
    }.isSuccess

    private fun isMine(text: ByteArray, signature: ByteArray) = Signature.getInstance(HOW).run {
        initVerify(own.public)
        update(text)
        verify(signature)
    }

    private fun sign(key: PrivateKey, text: ByteArray) = Signature.getInstance(HOW).run {
        initSign(key)
        update(text)
        sign()
    }

    private companion object {
        const val HOW = "SHA256withRSA"

        fun pair() = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    }
}
