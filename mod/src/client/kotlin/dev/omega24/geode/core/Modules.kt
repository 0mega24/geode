package dev.omega24.geode.core

import dev.omega24.geode.game.Keys
import dev.omega24.geode.loader.MixinCalls
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlin.io.path.readBytes

/**
 * Finds, starts, swaps and stops modules. A jar in the modules folder wins over the one inside Geode,
 * and is picked up when it appears, changes or goes away.
 */
object Modules {
    private const val TOGGLE = "toggle"
    private val SWITCH = listOf("on", "off", TOGGLE)

    private class LoadedModule(val module: Module, val hash: Int) {
        lateinit var switch: Setting<Boolean>
        var scope: Scope? = null
        var error: Throwable? = null
    }

    private val entries = sortedMapOf<String, LoadedModule>()
    private lateinit var settings: Settings
    private lateinit var folders: List<Path>

    /** The only module that may run now; null for all. */
    private var alone: String? = null
    private var blocked = emptyMap<String, String>()

    fun scopes() = entries.values.mapNotNull { it.scope }

    fun isRunning(id: String) = entries[id]?.scope != null

    /** The switch of the module that adds the command [word], while that does not run. */
    fun stopped(word: String): Setting<*>? =
        entries.values.find { it.scope == null && word in it.module.commands }?.switch

    internal fun open(settings: Settings, watcher: Watcher) {
        this.settings = settings
        // The dev build adds the Gradle output, so a build is enough to update a running game. New code that came
        // while the game runs has its own modules inside, and must not mix with those.
        val isFirst = Modules::class.java.classLoader === MixinCalls::class.java.classLoader
        folders = System
            .getProperty("geode.modules")
            ?.takeIf { isFirst }
            ?.split(java.io.File.pathSeparator)
            ?.map(Path::of)
            .orEmpty() +
            // A path is also a list of its parts, so it must be wrapped to be added as one.
            listOf(dataDir.resolve("modules").createDirectories())
        folders.forEach { watcher.watch(it, ::refresh) }
        Commands.add("modules", "list modules") { report() }
        Commands.add("perf", "time per module; with memory: also memory use", { listOf("memory") }) {
            if (it == "memory") Perf.countsMemory = !Perf.countsMemory
            Perf.report()
        }
        refresh()
    }

    fun close() = entries.keys.toList().forEach(::remove)

    /** Makes the running modules match the jars. */
    fun refresh() {
        val found = LinkedHashMap<String, Pair<ModuleJar, Int>>()
        for ((name, bytes) in bundled() + folders.flatMap(::jars).map { it.name to it.readBytes() }) {
            try {
                val jar = ModuleJar(bytes)
                found[jar.id] = jar to bytes.contentHashCode()
            } catch (e: Exception) {
                log.error("{} is not a module that Geode can load", name, e)
            }
        }
        (entries.keys - found.keys).forEach(::remove)
        for ((id, jar) in found) {
            if (entries[id]?.hash == jar.second) continue
            val module =
                try {
                    jar.first.create()
                } catch (e: Exception) {
                    log.error("The module {} did not load; the old one stays", id, e)
                    continue
                } catch (e: LinkageError) {
                    log.error("The module {} was built for another Geode; the old one stays", id, e)
                    continue
                }
            val isNew = entries[id] == null
            remove(id)
            add(module, jar.second)
            log.info("{} the module {}", if (isNew) "Loaded" else "Updated", id)
        }
    }

    /** Stops all modules but [id] until this is called with null. Their switches stay as they are. */
    fun runOnly(id: String?) {
        alone = id
        entries.values.toList().forEach {
            if (id == null) {
                startIfOn(it)
            } else if (it.module.id != id) {
                stop(it)
            }
        }
    }

    /** Modules that must not run, with the reason. The player cannot start them. */
    fun block(reasons: Map<String, String>) {
        val changed = (blocked.keys + reasons.keys).mapNotNull(entries::get)
        blocked = reasons
        for (entry in changed) {
            if (entry.module.id in reasons) stop(entry)
            startIfOn(entry)
        }
    }

    private fun startIfOn(entry: LoadedModule) {
        if (entry.switch.value) start(entry)
    }

    private fun add(module: Module, hash: Int) {
        module.settings = settings
        val entry = LoadedModule(module, hash)
        entry.switch =
            settings.add(
                module.id,
                SettingPlaces.groupOf(module.id) ?: SettingPlaces.name(module.id),
                module.onByDefault,
                Kind.Switch,
            ) {
                if (it) start(entry) else stop(entry)
            }
        Commands.add(module.id, SettingPlaces.title(entry.switch), { complete(entry, it) }) { command(entry, it) }
        entries[module.id] = entry
        startIfOn(entry)
    }

    private fun remove(id: String) {
        val entry = entries.remove(id) ?: return
        stop(entry)
        entry.switch.forget()
        Commands.remove(id)
    }

    private fun start(entry: LoadedModule) {
        if (entry.scope != null || (alone != null && alone != entry.module.id)) return
        blocked[entry.module.id]?.let {
            entry.error = IllegalStateException("switched off for everyone, $it")
            return
        }
        // A module that throws is stopped by itself; the game and the other modules go on.
        val scope = Scope(entry.module.id) { e ->
            log.error("The module {} failed and was stopped", entry.module.id, e)
            stop(entry)
            entry.error = e
        }
        entry.error = null
        entry.scope = scope
        try {
            with(entry.module) { scope.start() }
        } catch (e: Throwable) {
            scope.fail(e)
        }
    }

    private fun stop(entry: LoadedModule) {
        entry.scope?.stop()
        entry.scope = null
    }

    /** Runs [work] while only [one] of them runs, so no other has in its memory what stood in a file before. */
    fun <T> pausedFor(one: String, work: () -> T): T {
        val others = entries.filter { it.key != one && it.value.scope != null }.values
        others.forEach(::stop)
        try {
            return work()
        } finally {
            others.forEach(::start)
        }
    }

    private fun switch(entry: LoadedModule, on: Boolean) {
        entry.switch.set(Kind.Switch.show(on))
        // The switch may be on already while the module stopped because of an error.
        if (on) start(entry)
    }

    /** `recipes`, `recipes off`, `scoreboard card` or `scoreboard card off`. */
    private fun command(entry: LoadedModule, line: String): String {
        val id = entry.module.id
        val name = line.substringBefore(' ')
        val value = line.substringAfter(' ', "").trim()
        if (line.isEmpty()) {
            val title = SettingPlaces.title(entry.switch)
            val about = listOf(title, entry.module.help).filter { it.isNotEmpty() }.joinToString(". ")
            val state = "§f$id is ${colored(entry.switch.shown)}§7: $about"
            return (
                listOf(state) +
                    settings.of(id).filter { !it.isFolded || it.isChanged }.map {
                        "§7  ${it.name} §f${it.shown} §8${SettingPlaces.title(it)}"
                    }
            ).joinToString("\n") + entry.error?.let { "\n§cCrashed: ${it.message}" }.orEmpty()
        }
        Kind.Switch.parse(entry.switch.turned(line))?.let { on ->
            switch(entry, on)
            entry.error?.let { return "§c$id failed: ${it.message}" }
            return "§f$id is now ${colored(entry.switch.shown)}"
        }
        val setting = settings.of(id).firstOrNull { it.name == name }
            ?: return "§c$id has no setting $name" + if (entry.scope == null) " while off" else ""
        if (value.isEmpty()) {
            return "§f$id $name is currently ${colored(setting.shown)}§7: ${SettingPlaces.title(
                setting,
            )}"
        }
        Keys.refusal(setting.kind, value)?.let { return "§c$it" }
        if (!setting.set(setting.turned(value))) return "§c$value is not valid for $id $name"
        return "§f$id $name is now ${colored(setting.shown)}"
    }

    private fun colored(value: String) = if (value == "off") "§7off" else "§a$value"

    private fun complete(entry: LoadedModule, typed: List<String>): List<String> {
        val own = settings.of(entry.module.id)
        return when (typed.size) {
            0 -> SWITCH + own.map { it.name }
            1 -> own.firstOrNull { it.name == typed[0] }?.let { it.words() + "reset" }.orEmpty()
            else -> emptyList()
        }
    }

    private fun <T : Any> Setting<T>.words() = if (control is Kind.Switch) SWITCH else kind.choices.map(kind::show)

    /** What [word] says for a switch: `toggle` is the other one of on and off. */
    private fun Setting<*>.turned(word: String) =
        if (word == TOGGLE && control is Kind.Switch) Kind.Switch.show(now() != "on") else word

    /** What the settings screen shows of a module. */
    class Info(val module: Module, val switch: Setting<*>, val error: String?, val settings: List<Setting<*>>) {
        val isOn get() = switch.shown == "on"
    }

    fun all() = entries.values.map {
        val rows = settings.of(it.module.id).filterNot { s -> s.isFolded }
        val (layout, own) = rows.partition { s -> s.isLayout }
        Info(it.module, it.switch, it.error?.message, own + layout.filter { s -> s.hasRow })
    }

    fun set(id: String, on: Boolean) = entries[id]?.let { switch(it, on) }

    private fun report() =
        entries.values.joinToString("  ", "§eModules  ") {
            when {
                it.scope != null -> "§a${it.module.id}"
                it.error != null -> "§c${it.module.id} (failed)"
                else -> "§8${it.module.id} (off)"
            }
        }

    private fun bundled(): List<Pair<String, ByteArray>> {
        val loader = Modules::class.java.classLoader
        val names =
            loader.getResourceAsStream("geode-modules/list")?.use { it.readBytes().decodeToString().lines() }.orEmpty()
        return names.filter(String::isNotBlank).map {
            it to loader.getResourceAsStream("geode-modules/$it")!!.use { s -> s.readBytes() }
        }
    }
}
