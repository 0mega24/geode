package dev.omega24.geode.module.trial

import com.google.gson.JsonObject
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Stats
import java.nio.file.StandardOpenOption.APPEND
import java.nio.file.StandardOpenOption.CREATE
import java.time.Instant
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** New code can bring one thing to try. This asks for it in the chat, and keeps what you say in a file on this PC. */
class Main : Module() {
    override val page = Page.SYSTEM
    override val title = "Try new things"
    override val help = "When new code comes in while you play, it says what to look at"

    private class Ask(val id: String, val text: String)

    private val answers = dataDir.resolve("live/answers.jsonl")

    override fun Scope.start() {
        val good by setting("good", "Good key", "key.keyboard.f7", Kind.Key)
        val bad by setting("bad", "Bad key", "key.keyboard.f8", Kind.Key)
        // The core has the file: `make live TRY=...` puts it beside the code.
        val ask = Modules::class.java.getResourceAsStream("/geode-try")?.use { file ->
            val (id, text) = file.readBytes().decodeToString().split('\n', limit = 2)
            Ask(id, text.trim())
        }
        var isOpen = ask != null && !(answers.exists() && "\"id\":\"${ask.id}\"" in answers.readText())
        var isShown = false

        fun question() = "§dTry this: §f${ask?.text}\n§7Good §a[${good.shown}]§7, bad §c[${bad.shown}]"

        fun answer(answer: String, words: String): String {
            if (ask == null) return "§7Nothing to try now"
            isOpen = false
            write(ask, answer, words)
            return if (answer == "good") "§aNoted: good" else "§cNoted: bad §7$words"
        }
        Incoming.tick.listen { game ->
            if (isShown || !isOpen || game.player == null) return@listen
            isShown = true
            Chats.tell(question())
        }
        Incoming.key.listen { key ->
            if (!isOpen || key.isEmpty() || (key != good && key != bad)) return@listen
            Incoming.takeKey()
            Chats.tell(answer(if (key == good) "good" else "bad", ""))
            // The answer is safe already; what you type is more help.
            if (key == bad) Chats.write("/geode bad ")
        }
        command("try", "says again what to try") { if (ask == null) "§7Nothing to try now" else question() }
        command("good", "what you should try works") { answer("good", it) }
        command("bad", "what you should try is wrong; say what you saw") { answer("bad", it) }
    }

    private val String.shown get() = if (isEmpty()) "/geode" else InputConstants.getKey(this).displayName.string

    private fun write(ask: Ask, answer: String, words: String) {
        val line = JsonObject().apply {
            addProperty("id", ask.id)
            addProperty("at", Instant.now().toString())
            addProperty("version", Stats.version)
            addProperty("asked", ask.text)
            addProperty("answer", answer)
            addProperty("words", words)
            addProperty("place", "${Boards.place.island}, ${Boards.place.area}")
        }
        answers.parent.createDirectories()
        answers.writeText("$line\n", options = arrayOf(CREATE, APPEND))
    }
}
