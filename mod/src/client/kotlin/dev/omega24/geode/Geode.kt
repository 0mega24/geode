package dev.omega24.geode

import com.google.gson.JsonPrimitive
import com.mojang.blaze3d.platform.NativeImage
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.OldDefaults
import dev.omega24.geode.core.OwnFile
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.Watcher
import dev.omega24.geode.core.configDir
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.data.Switches
import dev.omega24.geode.data.Values
import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.Beams
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Bodies
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Commissions
import dev.omega24.geode.game.Gains
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.game.Kept
import dev.omega24.geode.game.Keys
import dev.omega24.geode.game.Kills
import dev.omega24.geode.game.Letters
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Moments
import dev.omega24.geode.game.NameTags
import dev.omega24.geode.game.Opening
import dev.omega24.geode.game.OwnArt
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.Party
import dev.omega24.geode.game.Press
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Scenery
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.Stock
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Words
import dev.omega24.geode.game.Worn
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Layers
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.UseMotion
import dev.omega24.geode.loader.MixinCalls
import dev.omega24.geode.loader.SwappableListener
import dev.omega24.geode.rei.ListLook
import dev.omega24.geode.rei.Rei
import dev.omega24.geode.rei.ReiPlugin
import dev.omega24.geode.ui.ChatButtons
import dev.omega24.geode.ui.Clicks
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.equipment.EquipmentAsset
import net.minecraft.world.item.equipment.trim.ArmorTrim
import net.minecraft.world.phys.Vec3
import java.util.Optional
import kotlin.io.path.createDirectories

/** Everything of Geode but the loader. A new one takes its place while the game runs. */
class Geode : MixinCalls {
    private val core = Scope("core") { log.error("A reader failed", it) }
    private lateinit var watcher: Watcher
    private var rei: Any? = null

    override fun rei() = rei

    override fun spare() = Moments

    override fun itemKey(stack: ItemStack) = SkyItems.id(stack).hashCode().toLong()

    override fun start(keptAcrossReload: MutableMap<String, Any>) {
        SwappableListener.of(ClientTickEvents.END_CLIENT_TICK).register {
            Incoming.tick.send(it)
            Perf.tick()
        }
        SwappableListener.of(ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE).register { _, it -> Incoming.world.send(it) }
        SwappableListener.of(ClientPlayConnectionEvents.DISCONNECT).register { _, game ->
            game.execute { Incoming.world.send(null) }
        }
        // The chat closes itself after the command, and would take the screen with it.
        Commands.open = { Minecraft.getInstance().let { it.schedule { it.gui.setScreen(SettingsScreen()) } } }
        Commands.add("edit", "move the parts of the HUD") {
            Minecraft.getInstance().let { it.schedule { it.gui.setScreen(HudEditor(null)) } }
            ""
        }
        Perf.watch(core)
        Perf.watch(Clicks.screens)
        Boards.start(core)
        Stats.start(core)
        Chats.start()
        Commissions.start(core)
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
        Keys.start(core)

        // A broken file is found before there is a chat to say it in.
        with(core) {
            Incoming.tick.listen { if (it.player != null) OwnFile.news().forEach(Chats::tell) }
        }
        watcher = Watcher(Minecraft.getInstance())
        val file = configDir.resolve("settings.json")
        // Since 0.2.0 a new player starts with the hotbar of the game and with rewards that add up in the chat.
        val before = OldDefaults(
            "0.2",
            mapOf("strip" to true, "grid" to true, "chat.adds" to false).mapValues { JsonPrimitive(it.value) },
        )
        val settings = Settings(file, before)
        watcher.watch(file, settings::load)
        val theme = configDir.resolve("theme.json")
        Theme.load(theme)
        watcher.watch(theme) { Theme.load(theme) }
        // The first is for updates and tests, the second is yours.
        val values = listOf(dataDir, configDir).map { it.resolve("values").createDirectories() }
        Values.load(values)
        values.forEach { watcher.watch(it) { Values.load(values) } }
        Commands.add("values", "texts and numbers of Hypixel that are changed on this PC") { Values.report() }
        Hud.start(core, settings)
        ChatButtons.start()
        Modules.open(settings, watcher)
        Switches.start()
        val hasRei = FabricLoader.getInstance().isModLoaded("roughlyenoughitems")
        if (hasRei) rei = ReiPlugin(core)
        val game = Minecraft.getInstance()
        // Nothing of this comes again by itself, so ask for it once.
        val isSwap = keptAcrossReload.remove("swapped") != null
        Letters.start(core, isSwap)
        if (isSwap) {
            OwnArt.onResourceManagerReload(game.resourceManager)
            Incoming.world.send(game.level)
            Incoming.tick.send(game)
            (keptAcrossReload.remove("actionBar") as? Component)?.let(Stats::again)
            (keptAcrossReload.remove("said") as? List<*>)?.filterIsInstance<Component>()?.let(ChatBox.said::addAll)
            when (keptAcrossReload.remove("screen")) {
                "settings" -> game.gui.setScreen(SettingsScreen())
                "edit" -> game.gui.setScreen(HudEditor(null))
                "menu" -> menuAgain(game)
            }
            if (hasRei) Rei.reload()
            // Nothing else shows that you look at new code.
            if (game.player != null) Chats.tell("§7New code: Geode §f${Stats.version}")
        }
    }

    /** The same menu of the server in a new screen: nothing is sent, and the items stay. */
    private fun menuAgain(game: Minecraft) {
        val old = game.gui.screen() ?: return
        val player = game.player ?: return
        val menu = (old as? AbstractContainerScreen<*>)?.menu
        // It gives the slots back their places; the new one may be the plain one of the game.
        if (menu != null) old.removed()
        when {
            menu is ChestMenu -> {
                game.gui.setScreen(ContainerScreen(menu, player.inventory, old.title))
            }

            menu is InventoryMenu -> {
                game.gui.setScreen(InventoryScreen(player))
            }

            else -> {
                old.resize(old.width, old.height)
            }
        }
    }

    override fun stop(keptAcrossReload: MutableMap<String, Any>) {
        val game = Minecraft.getInstance()
        Incoming.world.send(null)
        Modules.close()
        core.stop()
        watcher.stop()
        Stock.stop()
        Routes.stop()
        Stats.last?.let { keptAcrossReload["actionBar"] = it }
        keptAcrossReload["said"] = ChatBox.said.toList()
        keptAcrossReload["swapped"] = true
        val screen = game.gui.screen()
        // Only the kind of the screen goes over; the menu itself belongs to the game.
        when {
            screen == null -> {
                return
            }

            screen is SettingsScreen -> {
                keptAcrossReload["screen"] = "settings"
                game.gui.setScreen(null)
            }

            screen is HudEditor -> {
                keptAcrossReload["screen"] = "edit"
                game.gui.setScreen(null)
            }

            screen.javaClass.classLoader === javaClass.classLoader && screen !is AbstractContainerScreen<*> -> {
                game.gui.setScreen(null)
            }

            else -> {
                keptAcrossReload["screen"] = "menu"
            }
        }
    }

    override fun command(line: String) = Commands.run(line).let {
        MixinCalls.Answer(Theme.paint(it), it.startsWith("§c"))
    }

    override fun complete(line: String) = Commands.complete(line)

    override fun open() = Commands.open()

    override fun hudFirst(graphics: GuiGraphicsExtractor) {
        Look.dim(graphics)
        Waypoints.draw(graphics)
    }

    override fun hudLast(graphics: GuiGraphicsExtractor) {
        Hud.drawLast(graphics)
        TallTooltip.frame()
        Perf.frame(Minecraft.getInstance())
    }

    override fun underTooltip(graphics: GuiGraphicsExtractor) = Hud.drawUnderTooltip(graphics)

    override fun covers(vanilla: Identifier) = Hud.covers(vanilla)

    override fun vanilla(vanilla: Identifier, graphics: GuiGraphicsExtractor, draw: Runnable) =
        Hud.drawVanilla(vanilla, graphics, draw)

    override fun packet(packet: Packet<*>) = Incoming.handled(packet)

    override fun press(begins: Boolean) = if (begins) Press.begin() else Press.end()

    override fun down(event: KeyEvent) = Incoming.down(event)

    override fun up(event: KeyEvent) = Incoming.up(event)

    override fun down(button: MouseButtonInfo) = Incoming.down(button)

    override fun up(button: MouseButtonInfo) = Incoming.up(button)

    override fun hidesLetter() = Incoming.hidesLetter()

    override fun used(player: Player, hand: InteractionHand) = Incoming.used(player, hand)

    override fun usedBlock(at: BlockPos) = Incoming.usedBlock.send(at)

    override fun keeps(stack: ItemStack, slot: Int) = Kept.drop(stack, slot)

    override fun slotBehind(graphics: GuiGraphicsExtractor, slot: Slot) = Menus.drawBehind(graphics, slot)

    override fun slotOver(graphics: GuiGraphicsExtractor, slot: Slot) = Menus.drawOver(graphics, slot)

    override fun motion(slot: Slot) = Menus.motion(slot)

    override fun motionLight(graphics: GuiGraphicsExtractor, slot: Slot, time: Float) = UseMotion
        .light(graphics, slot.x, slot.y, 16, 16, time)

    override fun motionMove(graphics: GuiGraphicsExtractor, slot: Slot, time: Float) {
        UseMotion.move(graphics.pose(), slot.x + 8f, slot.y + 8f, time)
    }

    override fun slotUse(slot: Slot?, carried: ItemStack, input: ContainerInput, button: Int) = Menus
        .use(slot, carried, input, button)

    override fun slotKey(event: KeyEvent, slot: Slot?) = Menus.press(event, slot)

    override fun dress(screen: Screen?) = Menus.dress(screen)

    override fun keptCursor() = Menus.keptCursor()

    override fun holds(screen: Screen?) = Opening.holds(screen)

    override fun opens(open: Runnable) = Opening.opens(open)

    override fun delaysClose() = Opening.delaysClose()

    override fun wasClosed() = Opening.wasClosed()

    override fun listDraws(
        graphics: GuiGraphicsExtractor,
        part: MixinCalls.ListPart,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        isLit: Boolean,
    ) = ListLook.draw(graphics, part, x, y, width, height, isLit)

    override fun listIsOurs() = ListLook.isOurs

    override fun listGroup(graphics: GuiGraphicsExtractor, x: Int, y: Int, size: Int, joins: Int) =
        ListLook.group(graphics, x, y, size, joins)

    override fun listArrow(graphics: GuiGraphicsExtractor, x: Int, y: Int, size: Int, isNext: Boolean, isLit: Boolean) =
        ListLook.arrow(graphics, x, y, size, isNext, isLit)

    override fun listTextColor() = Theme.quiet

    override fun listBottom() = ListLook.bottom()

    override fun guiScale(screen: Screen?, normal: Int) = Look.guiScale(screen, normal)

    override fun camera(at: Vec3) = Look.camera(at)

    override fun zoom() = Look.zoom()

    override fun wheel(by: Double) = Look.wheel(by)

    override fun turn(x: Double, y: Double) = Look.turn(x, y)

    override fun glows(entity: Entity) = Look.glows(entity)

    override fun resources(manager: ResourceManager) = OwnArt.onResourceManagerReload(manager)

    override fun bodyColor(state: EntityRenderState, tint: Int) = Bodies.color(state, tint)

    override fun bodyTexture(state: EntityRenderState, texture: Identifier) = Bodies.texture(state, texture)

    override fun armor(stack: ItemStack, sent: Optional<ResourceKey<EquipmentAsset>>) = OwnArt.armor(stack, sent)

    override fun chatIsOurs() = ChatBox.isOurs

    override fun chatHeight(height: Int) = if (ChatBox.isOurs) ChatBox.height(height) else height

    override fun chatWidth(width: Int) = if (ChatBox.isOurs) ChatBox.width(width) else width

    override fun chatBottom(bottom: Int) = if (ChatBox.isOurs) ChatBox.bottom() else bottom

    override fun chatPeeks() = ChatBox.isPeeking

    override fun chatShows(message: GuiMessage) = ChatBox.shows(message)

    override fun chatMark(message: GuiMessage) = ChatBox.mark(message)

    override fun chatHasBoxes() = ChatBox.hasBoxes

    override fun chatUpper(draw: Runnable) = ChatBox.upper(draw)

    override fun chatPart(lines: List<GuiMessage.Line>) = ChatBox.part(lines)

    override fun chatScroll(lines: Int) = ChatBox.scroll(lines)

    override fun chatKept(most: Int) = ChatBox.KEPT

    override fun dye(stack: ItemStack, color: Int) = ItemLooks.dye(stack, color)

    override fun itemName(stack: ItemStack, name: Component) = ItemLooks.name(stack, name)

    override fun glint(stack: ItemStack, glint: Boolean) = ItemLooks.glint(stack, glint)

    override fun itemModel(stack: ItemStack, model: Identifier?) = ItemLooks.model(stack, model)

    override fun trim(stack: ItemStack, trim: ArmorTrim?) = ItemLooks.trim(stack, trim)

    override fun isSameItem(old: ItemStack, now: ItemStack) = Look.isSame(old, now)

    override fun words(text: String) = Words.change(text)

    override fun words(text: FormattedCharSequence) = Words.change(text)

    override fun changesWords() = Words.isOn

    override fun letters(manager: ResourceManager, file: Identifier, plain: NativeImage) =
        Letters.picture(manager, file, plain)

    override fun newLetters() {
        Texts.forget()
        ChatBox.newLetters()
    }

    override fun isFlat() = Layers.isFlat

    override fun menuDim() = Look.menuDim()

    /** On SkyBlock the vanilla effects are always the same few, and their list stands in the way of the item list. */
    override fun hidesEffects() = Boards.place.inSkyBlock

    override fun titleSize() = Look.titles()

    override fun tooltipRoom(screenHeight: Int) = TallTooltip.room(screenHeight)

    override fun tooltipSize(room: Int, height: Int) = TallTooltip.size(room, height)

    override fun tooltipTop(room: Int, height: Int, y: Int) = TallTooltip.place(room, height, y)

    override fun tooltipWheel(by: Double) = TallTooltip.wheel(by)

    override fun tooltipDraws(graphics: GuiGraphicsExtractor, lines: List<ClientTooltipComponent>, x: Int, y: Int) =
        TallTooltip.draw(graphics, lines, x, y)

    override fun hides(entity: Entity) = Look.hides(entity)

    override fun hides(particle: ParticleOptions) = Look.hides(particle)

    override fun mutes(sound: SoundInstance) = Look.mutes(sound)

    override fun loudness(sound: SoundInstance) = Look.loudness(sound)

    override fun light() = Look.light()

    override fun skyTime() = Look.skyTime()

    override fun clearFluids() = Look.isClear()

    override fun fire() = Look.fire()

    override fun hasFrontView() = Look.hasFrontView()

    override fun hand() = Look.hand

    override fun swing(partialTicks: Float) = Look.swing(partialTicks)

    override fun outline() = Look.outline

    override fun nameSize() = Look.nameSize()

    override fun nameTag(entity: Entity, at: Vec3) = NameTags.place(entity, at)

    override fun showsOwnName() = Look.hasOwnName

    override fun ownSize() = Look.ownSize()

    override fun body(entity: Entity, state: EntityRenderState) = Bodies.extract(entity, state)
}
