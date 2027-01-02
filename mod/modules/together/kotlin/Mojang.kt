package dev.omega24.geode.module.together

import com.mojang.authlib.exceptions.AuthenticationException
import dev.omega24.geode.together.ChatKey
import dev.omega24.geode.together.Player
import dev.omega24.geode.together.Proof
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.player.ProfileKeyPair
import java.io.IOException
import java.security.Signature
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Who you are for Mojang. Your Minecraft token goes to Mojang alone, as when you join any server. */
class Mojang(private val game: Minecraft) {
    val player = game.user.run {
        Player(name, "$profileId") { server ->
            try {
                game.services().sessionService().joinServer(profileId, accessToken, server)
            } catch (e: AuthenticationException) {
                throw IOException("Mojang does not confirm the sign-in: ${e.message.orEmpty()}", e)
            }
        }
    }

    val chatKey = ChatKey(::sign) { text, signature ->
        game.services().profileKeySignatureValidator()?.validate(text, signature) == true
    }

    private fun sign(text: ByteArray): Proof? {
        val pair = pair() ?: return null
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(pair.privateKey)
            update(text)
            sign()
        }
        val theirs = pair.publicKey.data
        return Proof(theirs.expiresAt.toEpochMilli(), theirs.key.encoded, theirs.keySignature, signature)
    }

    /** The game looks after this key on its own thread, and asks Mojang for a new one when it is old. */
    private fun pair(): ProfileKeyPair? = try {
        CompletableFuture
            .supplyAsync({ game.profileKeyPairManager.prepareKeyPair() }, game)
            .thenCompose { it }
            .get(LONGEST_S, TimeUnit.SECONDS)
            .orElse(null)
    } catch (e: ExecutionException) {
        throw IOException("no chat key", e)
    } catch (e: TimeoutException) {
        throw IOException("no chat key in time", e)
    }

    private companion object {
        const val LONGEST_S = 10L
    }
}
