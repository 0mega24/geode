package dev.omega24.geode.module.keys

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.core.configDir
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Keys
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.Screen
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText

/** One key or one short word is one command, never more: Hypixel does not allow macros. */
class Main : Module() {
    override val page = SettingsPage.KEYS
    override val title = "Menu keys and command aliases"
    override val help = "/geode hotkey, /geode short"
    override val screen = { parent: Screen? -> KeysScreen(binds, parent) }

    private val binds by lazy { Binds(configDir.resolve("keys.json")) }

    override fun Scope.start() {
        binds.load()
        Keys.more = { binds.keys.map { Keys.Used(it.key, it.line) } }
        onStop { Keys.more = { emptyList() } }
        val turns = HashMap<Bind, Int>()
        GameEvents.key.listen { key ->
            if (!Boards.place.inSkyBlock) return@listen
            val bind = binds.find(key, Boards.place.island.contains("Catacombs"), GameEvents::isDown) ?: return@listen
            val isShared = Keys.mappings(key).isNotEmpty()
            if (isShared && bind.winner == Bind.Winner.GAME) return@listen
            if (!isShared || bind.winner == Bind.Winner.MINE || bind.isWritten) GameEvents.takeKey()
            val turn = turns.merge(bind, 1, Int::plus)!! - 1
            val line = bind.lines[turn % bind.lines.size]
            if (bind.isWritten) Chats.write(line) else Chats.send(line)
        }
        Chats.words(this) { binds.words }
        completion()
        val picks by setting("picks", "Pet, set and loadout keys", PICKS, KEYS)
        val pages by setting("pages", "Page keys", "left right", KEYS)
        val off by setting("takeOff", "Take off key", "backspace", KEYS)
        menuKeys({ picks }, { pages }, { off })
        command("hotkey", "add alt+c /craft, or remove alt+c", ::next) { change(it) }
        command("short", "add h /warp hub, or remove h", { typed ->
            if (typed.isEmpty()) {
                listOf("add", "remove")
            } else if (typed == listOf("remove")) {
                binds.words.keys.toList()
            } else {
                emptyList()
            }
        }) { short(it) }
    }

    private fun next(typed: List<String>) = if (typed.isEmpty()) listOf("add", "remove", "import") else emptyList()

    private fun change(text: String): String {
        val (what, keys, line) = (text.split(' ', limit = 3) + listOf("", "")).take(3)
        val (key, with) = Binds.keys(keys)
        val others = binds.keys.filterNot { it.key == key && it.with == with }
        return when {
            what == "import" -> {
                import(binds)
            }

            what == "add" && listOf(key, with).any { it.isNotEmpty() && Kind.Key.find(it) == null } -> {
                "§cThe game has no key called $keys"
            }

            what == "add" && Keys.control(key) != null -> {
                "§c${Keys.refusal(key)}"
            }

            what == "add" && line.isNotBlank() -> {
                // With a second key held it is no longer the key of the game.
                val winner = if (with.isEmpty()) Bind.Winner.GAME else Bind.Winner.MINE
                binds.set(others + Bind(key, with, line, winner = winner))
                "§a$keys §7sends §b$line"
            }

            what == "remove" && others.size < binds.keys.size -> {
                binds.set(others)
                "§7$keys sends nothing now"
            }

            else -> {
                "§cSuch as /geode hotkey add alt+c /craft"
            }
        }
    }

    private fun short(text: String): String {
        val (what, word, line) = (text.split(' ', limit = 3) + listOf("", "")).take(3)
        val name = word.removePrefix("/")
        return when {
            what == "add" && Chats.isTaken(name) -> {
                "§cThe server has a command /$name already"
            }

            what == "add" && line.isNotBlank() -> {
                binds.set(words = binds.words + (name to line.removePrefix("/")))
                Chats.complete()
                "§a/$name §7runs §b/${line.removePrefix("/")}"
            }

            what == "remove" && name in binds.words -> {
                binds.set(words = binds.words - name)
                "§7/$name is gone"
            }

            else -> {
                "§cSuch as /geode short add h /warp hub"
            }
        }
    }

    companion object {
        private val KEYS = ListSetting("Add a key", key = { Binds.keys(it).first })
        private const val PICKS = "1 2 3 4 5 6 7 8 9 0 minus equal"

        /** The newest `commandkeys.json` of this instance or of the others beside it. */
        val commandKeys: Path? by lazy {
            val game = FabricLoader
                .getInstance()
                .gameDir
                .toAbsolutePath()
                .normalize()
            val instances = game.parent?.parent?.takeIf {
                it.isDirectory() && game.parent.resolve("instance.cfg").exists()
            }
            val games = instances?.listDirectoryEntries().orEmpty().map { it.resolve(game.fileName) } + game
            games.map { it.resolve("config/commandkeys.json") }.filter { it.exists() }.maxByOrNull {
                it.getLastModifiedTime()
            }
        }

        fun import(binds: Binds): String {
            val file = commandKeys ?: return "§cThere is no commandkeys.json in your instances"
            val new = try {
                Binds.commandKeys(file.readText())
            } catch (e: RuntimeException) {
                return "§c$file cannot be read: ${e.message}"
            }.filter { one -> binds.keys.none { it.key == one.key && it.with == one.with } }
            val (wrong, right) = new.partition { Keys.control(it.key) != null }
            binds.set(binds.keys + right)
            val left = if (wrong.isEmpty()) "" else "§7, not ${wrong.size} that the game needs to walk or fight"
            return "§aAdded ${right.size} keys of CommandKeys$left"
        }
    }
}
