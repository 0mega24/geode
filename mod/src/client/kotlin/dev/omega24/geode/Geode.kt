package dev.omega24.geode

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.Watcher
import dev.omega24.geode.core.configDir
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier

object Geode : ClientModInitializer {
    override fun onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register {
            Incoming.tick.send(it)
            Perf.count(Cost.TICK)
        }
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register { _, level -> Incoming.world.send(level) }
        ClientPlayConnectionEvents.DISCONNECT.register { _, game -> game.execute { Incoming.world.send(null) } }
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("geode", "hud")) { graphics, _ ->
            Incoming.hud.send(graphics)
            Perf.count(Cost.FRAME)
        }
        Commands.register()
        Boards.start(Scope("core"))

        val watcher = Watcher(Minecraft.getInstance())
        val file = configDir.resolve("settings.json")
        val settings = Settings(file)
        watcher.watch(file, settings::load)
        Modules.open(settings, watcher)
    }
}
