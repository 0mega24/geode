package dev.omega24.geode.core

import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlin.io.path.readBytes

/**
 * Finds, starts, swaps and stops modules. A jar in the modules folder wins over the one inside Geode,
 * and is picked up when it appears, changes or goes away.
 */
object Modules {
    private class Entry(val module: Module, val hash: Int) {
        lateinit var switch: Setting<Boolean>
        var scope: Scope? = null
        var error: Throwable? = null
    }

    private val entries = sortedMapOf<String, Entry>()
    private lateinit var settings: Settings
    private lateinit var folders: List<Path>

    fun scopes() = entries.values.mapNotNull { it.scope }

    fun isRunning(id: String) = entries[id]?.scope != null

    internal fun open(settings: Settings, watcher: Watcher) {
        this.settings = settings
        // The dev build adds the Gradle output, so a build is enough to update a running game.
        folders = System
            .getProperty("geode.modules")
            ?.split(java.io.File.pathSeparator)
            ?.map(Path::of)
            .orEmpty() +
            // A path is also a list of its parts, so it must be wrapped to be added as one.
            listOf(dataDir.resolve("modules").createDirectories())
        folders.forEach { watcher.watch(it, ::refresh) }
        Commands.add("modules", "list the modules") { report() }
        Commands.add("on", "start a module") { switch(it, true) }
        Commands.add("off", "stop a module") { switch(it, false) }
        Commands.add("perf", "time that each module uses") { Perf.report() }
        refresh()
    }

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

    private fun add(module: Module, hash: Int) {
        module.settings = settings
        val entry = Entry(module, hash)
        entry.switch = settings.switch(module.id, module.onByDefault) { if (it) start(entry) else stop(entry) }
        entries[module.id] = entry
        if (entry.switch.value) start(entry)
    }

    private fun remove(id: String) {
        val entry = entries.remove(id) ?: return
        stop(entry)
        entry.switch.forget()
    }

    private fun start(entry: Entry) {
        if (entry.scope != null) return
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

    private fun stop(entry: Entry) {
        entry.scope?.stop()
        entry.scope = null
    }

    private fun switch(id: String, on: Boolean): String {
        val entry = entries[id] ?: return "§cNo module is called $id\n${report()}"
        entry.switch.value = on
        // The switch may be on already while the module stopped because of an error.
        if (on) start(entry)
        entry.error?.let { return "§c$id failed: §7${it.message}" }
        return if (on) "§f$id §aon" else "§f$id §7off"
    }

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
