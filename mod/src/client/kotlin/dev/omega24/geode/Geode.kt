package dev.omega24.geode

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.Watcher
import dev.omega24.geode.core.configDir
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import dev.omega24.geode.data.Switches
import dev.omega24.geode.data.Values
import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.Beams
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Gains
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Kills
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.OwnArt
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.Party
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Scenery
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.Stock
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Worn
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.ChatButtons
import dev.omega24.geode.ui.Clicks
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.resource.v1.ResourceLoader
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import kotlin.io.path.createDirectories

object Geode : ClientModInitializer {
    override fun onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register {
            Incoming.tick.send(it)
            Perf.tick()
        }
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register { _, level -> Incoming.world.send(level) }
        ClientPlayConnectionEvents.DISCONNECT.register { _, game -> game.execute { Incoming.world.send(null) } }
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("geode", "hud")) { graphics, _ ->
            Hud.drawLast(graphics)
            Perf.frame(Minecraft.getInstance())
        }
        HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("geode", "dim")) { graphics, _ ->
            Look.dim(graphics)
            Waypoints.draw(graphics)
        }
        ResourceLoader.registerBuiltinPack(
            Identifier.fromNamespaceAndPath("geode", "smooth-font"),
            FabricLoader.getInstance().getModContainer("geode").orElseThrow(),
            Component.literal("Geode smooth font"),
            PackActivationType.DEFAULT_ENABLED,
        )
        OwnArt.start()
        Commands.register()
        // The chat closes itself after the command, and would take the screen with it.
        Commands.open = { Minecraft.getInstance().let { it.schedule { it.gui.setScreen(SettingsScreen()) } } }
        Commands.add("edit", "move the parts of the HUD") {
            Minecraft.getInstance().let { it.schedule { it.gui.setScreen(HudEditor(null)) } }
            ""
        }
        val core = Scope("core") { log.error("A reader failed", it) }
        Perf.watch(core)
        Perf.watch(Clicks.screens)
        Boards.start(core)
        Stats.start(core)
        Chats.start()
        Menus.start()
        Stock.start(core)
        Owned.start(core)
        Worn.start(core)
        Goals.start(core)
        Waypoints.start(core)
        Routes.start(core)
        TallTooltip.start()
        Beams.start()
        Mobs.start(core)
        Scenery.start()
        Gains.start(core)
        Kills.start(core)
        Session.start(core)
        Party.start(core, Minecraft.getInstance().user.name)
        Ability.start(core)

        val watcher = Watcher(Minecraft.getInstance())
        val file = configDir.resolve("settings.json")
        val settings = Settings(file)
        watcher.watch(file, settings::load)
        val theme = configDir.resolve("theme.json")
        Theme.load(theme)
        watcher.watch(theme) { Theme.load(theme) }
        // The first is for updates and tests, the second is yours.
        val values = listOf(dataDir, configDir).map { it.resolve("values").createDirectories() }
        Values.load(values)
        values.forEach { watcher.watch(it) { Values.load(values) } }
        Commands.add("values", "texts and numbers of Hypixel that are changed on this PC") { Values.report() }
        Hud.start(settings)
        ChatButtons.start()
        Modules.open(settings, watcher)
        Switches.start()
    }
}
