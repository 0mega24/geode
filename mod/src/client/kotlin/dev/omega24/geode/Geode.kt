package dev.omega24.geode

import com.google.gson.JsonPrimitive
import com.mojang.blaze3d.pipeline.RenderTarget
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.resource.GraphicsResourceAllocator
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.MovedSettings
import dev.omega24.geode.core.OldDefaults
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.Watcher
import dev.omega24.geode.core.configDir
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.RemoteSwitches
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.AsWritten
import dev.omega24.geode.game.Bags
import dev.omega24.geode.game.Beams
import dev.omega24.geode.game.BlockLooks
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Commissions
import dev.omega24.geode.game.DungeonRooms
import dev.omega24.geode.game.FontTextureSwap
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.GeodeTextures
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.InventoryChanges
import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.game.KeepMenuUntilLoaded
import dev.omega24.geode.game.Keys
import dev.omega24.geode.game.Kills
import dev.omega24.geode.game.LockedItems
import dev.omega24.geode.game.MenuBlur
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.MixinEvents
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.NameTags
import dev.omega24.geode.game.OneActionPerPress
import dev.omega24.geode.game.OriginalMenu
import dev.omega24.geode.game.OwnPet
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.Party
import dev.omega24.geode.game.PetInfo
import dev.omega24.geode.game.Phone
import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.TextReplacements
import dev.omega24.geode.game.TintedMobs
import dev.omega24.geode.game.TrimFolder
import dev.omega24.geode.game.TrueLevels
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.WorldDrawing
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WornEquipment
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatChanges
import dev.omega24.geode.hud.ChatMotion
import dev.omega24.geode.hud.GameHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudDrawing
import dev.omega24.geode.hud.Layers
import dev.omega24.geode.hud.OpenTabs
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.TallTooltip
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.UseMotion
import dev.omega24.geode.hud.VanillaHud
import dev.omega24.geode.hud.rowsOf
import dev.omega24.geode.loader.MixinCalls
import dev.omega24.geode.loader.SwappableListener
import dev.omega24.geode.rei.ListLook
import dev.omega24.geode.rei.Rei
import dev.omega24.geode.rei.ReiPlugin
import dev.omega24.geode.ui.ChatButtons
import dev.omega24.geode.ui.Clicks
import dev.omega24.geode.ui.DropDown
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.OriginalButton
import dev.omega24.geode.ui.PartMenu
import dev.omega24.geode.ui.RowPointer
import dev.omega24.geode.ui.SettingsScreen
import dev.omega24.geode.ui.TabWriter
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.hypixel.modapi.HypixelModAPI
import net.hypixel.modapi.fabric.event.HypixelModAPICallback
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import net.minecraft.client.CameraType
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.resources.model.EquipmentClientInfo
import net.minecraft.client.resources.palette.PalettedTextureManager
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
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.equipment.EquipmentAsset
import net.minecraft.world.item.equipment.trim.ArmorTrim
import net.minecraft.world.phys.Vec3
import java.util.Optional
import java.util.function.Function
import kotlin.io.path.createDirectories

/** Everything of Geode but the loader. A new one takes its place while the game runs. */
class Geode : MixinCalls {
    private val core = Scope("core") { log.error("A reader failed", it) }
    private lateinit var watcher: Watcher
    private var rei: Any? = null

    override fun rei() = rei

    override fun spare() = MixinEvents

    override fun itemKey(stack: ItemStack) = SkyItems.id(stack).hashCode().toLong()

    override fun start(keptAcrossReload: MutableMap<String, Any>) {
        SwappableListener.of(ClientTickEvents.END_CLIENT_TICK).register {
            GameEvents.tick.send(it)
            Perf.tick()
        }
        SwappableListener.of(ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE).register { _, it ->
            GameEvents.world.send(it)
        }
        SwappableListener.of(ClientPlayConnectionEvents.DISCONNECT).register { _, game ->
            game.execute { GameEvents.world.send(null) }
        }
        hearHypixel()
        // The chat closes itself after the command, and would take the screen with it.
        Commands.open = { Minecraft.getInstance().let { it.schedule { it.gui.setScreen(SettingsScreen()) } } }
        Commands.add("edit", "move HUD parts") {
            Minecraft.getInstance().let { it.schedule { it.gui.setScreen(HudEditor(null)) } }
            ""
        }
        Perf.watch(core)
        Perf.watch(Clicks.screens)
        Boards.start(core)
        ScreenTextReader.start(core)
        Chats.start()
        Commissions.start(core)
        Phone.start(core)
        BlockLooks.start(core)
        Menus.start()
        StorageContents.start(core)
        Owned.start(core)
        Bags.start(core)
        WornEquipment.start(core)
        Goals.start(core)
        Waypoints.start(core)
        Routes.start(core)
        TallTooltip.start()
        Beams.start()
        Mobs.start(core)
        DungeonRooms.start(core)
        WorldDrawing.start { !VanillaHud.isPageOpen }
        InventoryChanges.start(core)
        Kills.start(core)
        Session.start(core)
        Party.start(core, Minecraft.getInstance().user)
        Ability.start(core)
        Keys.start(core)

        // A broken file is found before there is a chat to say it in.
        with(core) { GameEvents.tick.listen { if (it.player != null) SafeFile.news().forEach(Chats::tell) } }
        watcher = Watcher(Minecraft.getInstance())
        val file = configDir.resolve("settings.json")
        // Since 0.2.0 a new player starts with the hotbar of the game and with rewards that add up in the chat.
        val before = OldDefaults(
            "0.2",
            mapOf("strip" to true, "grid" to true, "chat.adds" to false).mapValues { JsonPrimitive(it.value) },
        )
        val settings = Settings(file, before, MovedSettings.ALL + PetInfo.JOINED)
        watcher.watch(file, settings::load)
        val theme = configDir.resolve("theme.json")
        Theme.load(theme)
        watcher.watch(theme) { Theme.load(theme) }
        // The first is for updates and tests, the second is yours.
        val values = listOf(dataDir, configDir).map { it.resolve("values").createDirectories() }
        HypixelValues.load(values)
        values.forEach { watcher.watch(it) { HypixelValues.load(values) } }
        watcher.watch(TrimFolder.OWN.path) { TrimFolder.OWN.changed() }
        Commands.add("values", "hypixel values changed on this PC") { HypixelValues.report() }
        Hud.start(core, settings)
        OwnPet.start(core, settings)
        RomanLevels.start(core, settings) {
            Texts.forget()
            Style.changed()
            ChatBox.redraw()
        }
        TrueLevels.start(core, settings)
        DropDown.start()
        PartMenu.start()
        ChatButtons.start()
        TabWriter.start()
        OriginalButton.start()
        RowPointer.start()
        Modules.open(settings, watcher)
        RemoteSwitches.start()
        val hasRei = FabricLoader.getInstance().isModLoaded("roughlyenoughitems")
        if (hasRei) rei = ReiPlugin(core)
        val game = Minecraft.getInstance()
        // Nothing of this comes again by itself, so ask for it once.
        val isSwap = keptAcrossReload.remove("swapped") != null
        FontTextureSwap.start(core, isSwap)
        if (isSwap) {
            GeodeTextures.onResourceManagerReload(game.resourceManager)
            GameEvents.world.send(game.level)
            (keptAcrossReload.remove("place") as? ClientboundLocationPacket)?.let(Boards::hear)
            GameEvents.tick.send(game)
            (keptAcrossReload.remove("actionBar") as? Component)?.let(ScreenTextReader::again)
            (keptAcrossReload.remove("said") as? List<*>)?.let(OpenTabs.heard::again)
            when (keptAcrossReload.remove("screen")) {
                "settings" -> game.gui.setScreen(SettingsScreen())
                "edit" -> game.gui.setScreen(HudEditor(null))
                "menu" -> game.gui.screen()?.let(OriginalMenu::again)
            }
            if (hasRei) Rei.reload()
            // Nothing else shows that you look at new code.
            if (game.player != null) Chats.tell("§7New version: Geode §f${ScreenTextReader.version}")
        }
    }

    /** New code asks for the place again, which does nothing the second time. */
    private fun hearHypixel() {
        HypixelModAPI.getInstance().subscribeToEventPacket(ClientboundLocationPacket::class.java)
        SwappableListener.of(HypixelModAPICallback.EVENT).register { packet ->
            Minecraft.getInstance().execute { GameEvents.hypixel.send(packet) }
        }
    }

    override fun stop(keptAcrossReload: MutableMap<String, Any>) {
        val game = Minecraft.getInstance()
        Boards.told?.let { keptAcrossReload["place"] = it }
        GameEvents.world.send(null)
        Modules.close()
        core.stop()
        watcher.stop()
        StorageContents.stop()
        Routes.stop()
        ScreenTextReader.last?.let { keptAcrossReload["actionBar"] = it }
        keptAcrossReload["said"] = OpenTabs.heard.keep()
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

    override fun command(line: String) = Chats.answer(line)

    override fun complete(line: String) = Commands.complete(line)

    override fun open() = Commands.open()

    override fun hudFirst(graphics: GuiGraphicsExtractor) {
        WorldRenderTweaks.dim(graphics)
        WorldRenderTweaks.freeze(graphics)
        if (!VanillaHud.isPageOpen) Waypoints.draw(graphics)
    }

    override fun hudLast(graphics: GuiGraphicsExtractor) {
        HudDrawing.drawLast(graphics)
        TallTooltip.frame()
        Perf.frame(Minecraft.getInstance())
    }

    override fun underTooltip(graphics: GuiGraphicsExtractor) {
        HudDrawing.drawUnderTooltip(graphics)
        OriginalButton.look(graphics)
        RowPointer.look(graphics)
    }

    override fun covers(vanilla: Identifier) = VanillaHud.covers(vanilla) || VanillaHud.isUnderPage(vanilla)

    override fun vanilla(vanilla: Identifier, graphics: GuiGraphicsExtractor, draw: Runnable) =
        GameHud.draw(vanilla, graphics, draw)

    override fun packet(packet: Packet<*>) = GameEvents.handled(packet)

    override fun press(begins: Boolean) = if (begins) OneActionPerPress.begin() else OneActionPerPress.end()

    override fun down(event: KeyEvent) = GameEvents.down(event)

    override fun up(event: KeyEvent) = GameEvents.up(event)

    override fun down(button: MouseButtonInfo) = OriginalButton.press(button) || GameEvents.down(button)

    override fun up(button: MouseButtonInfo) = GameEvents.up(button)

    override fun hidesLetter() = GameEvents.hidesLetter()

    override fun used(player: Player, hand: InteractionHand) = GameEvents.used(player, hand)

    override fun usedBlock(at: BlockPos) = GameEvents.usedBlock.send(at)

    override fun keeps(stack: ItemStack, slot: Int) = LockedItems.drop(stack, slot)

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

    override fun isBroken(screen: Screen) = OriginalMenu.isBroken(screen)

    override fun broke(screen: Screen, error: Throwable) = OriginalMenu.broke(screen.title.string, error, screen)

    override fun holds(screen: Screen?) = KeepMenuUntilLoaded.holds(screen)

    override fun opens(open: Runnable) = KeepMenuUntilLoaded.opens(open)

    override fun delaysClose() = KeepMenuUntilLoaded.delaysClose()

    override fun wasClosed() = KeepMenuUntilLoaded.wasClosed()

    override fun listDraws(
        graphics: GuiGraphicsExtractor,
        part: MixinCalls.ItemListElement,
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

    override fun listGap() = if (ListLook.isOurs) Space.EDGE else 0

    override fun guiScale(screen: Screen?, normal: Int) = WorldRenderTweaks.guiScale(screen, normal)

    override fun camera(at: Vec3) = WorldRenderTweaks.camera(at)

    override fun zoom() = WorldRenderTweaks.zoom()

    override fun wheel(by: Double) = WorldRenderTweaks.wheel(by)

    override fun turn(x: Double, y: Double) = WorldRenderTweaks.turn(x, y)

    override fun glows(entity: Entity) = WorldRenderTweaks.glows(entity)

    override fun resources(manager: ResourceManager) = GeodeTextures.onResourceManagerReload(manager)

    override fun bodyColor(state: EntityRenderState, tint: Int) = TintedMobs.color(state, tint)

    override fun bodyTexture(state: EntityRenderState, texture: Identifier) = TintedMobs.texture(state, texture)

    override fun armor(stack: ItemStack, sent: Optional<ResourceKey<EquipmentAsset>>) = GeodeTextures.armor(stack, sent)

    override fun chatIsOurs() = ChatBox.takesMessages

    override fun chatHeight(height: Int) = if (ChatBox.isOurs) ChatBox.height(height) else height

    override fun chatWidth(width: Int) = if (ChatBox.isOurs) ChatBox.width(width) else width

    override fun chatBottom(bottom: Int) = ChatBox.bottom(bottom)

    override fun chatPeeks() = ChatBox.isPeeking

    override fun chatShows(message: GuiMessage) = ChatBox.shows(message)

    override fun chatMark(message: GuiMessage) = ChatBox.mark(message)

    override fun chatHasBoxes() = ChatBox.hasBoxes

    override fun chatUpper(draw: Runnable) = ChatBox.upper(draw)

    override fun chatPart(lines: List<GuiMessage.Line>) = ChatBox.part(lines)

    override fun chatScroll(lines: Int) = ChatBox.scroll(lines)

    override fun chatTakesPlace(message: GuiMessage) = ChatChanges.takesPlace(message)

    override fun chatPushes(message: GuiMessage) = ChatBox.pushes(message)

    override fun chatSlide(line: GuiMessage.Line) = ChatMotion.slide(line)

    override fun chatInput() = ChatMotion.input()

    override fun chatHasMenu() = ChatButtons.hasMenu

    override fun chatKept(most: Int) = ChatBox.KEPT

    override fun dye(stack: ItemStack, color: Int) = ItemLooks.dye(stack, color)

    override fun itemName(stack: ItemStack, name: Component) = ItemLooks.name(stack, name)

    override fun glint(stack: ItemStack, glint: Boolean) = ItemLooks.glint(stack, glint)

    override fun itemModel(stack: ItemStack, model: Identifier?) = ItemLooks.model(stack, model)

    override fun trim(stack: ItemStack, trim: ArmorTrim?) = ItemLooks.trim(stack, trim)

    override fun trimTexture(
        stack: ItemStack,
        layer: EquipmentClientInfo.LayerType,
        usual: PalettedTextureManager.Handle,
    ) = ItemLooks.trimTexture(stack, layer, usual)

    override fun isSameItem(old: ItemStack, now: ItemStack) = WorldRenderTweaks.isSame(old, now)

    override fun words(text: String) = TextReplacements.change(text)

    override fun words(text: FormattedCharSequence) = TextReplacements.change(text)

    override fun changesWords() = TextReplacements.isOn

    override fun asWritten(text: FormattedCharSequence) = AsWritten(text)

    override fun chatRows(message: GuiMessage, split: Function<GuiMessage, List<FormattedCharSequence>>) =
        rowsOf(message, ChatBox.newestRow, split::apply)

    override fun letters(manager: ResourceManager, file: Identifier, plain: NativeImage) =
        FontTextureSwap.picture(manager, file, plain)

    override fun newLetters() {
        Texts.forget()
        ChatBox.newLetters()
    }

    override fun isFlat() = Layers.isFlat

    override fun menuDim() = WorldRenderTweaks.menuDim()

    override fun menuBlur() = MenuBlur.ask(WorldRenderTweaks.menuBlur())

    override fun drawMenuBlur(main: RenderTarget, pool: GraphicsResourceAllocator) = MenuBlur.draw(main, pool)

    /** On SkyBlock the vanilla effects are always the same few, and their list stands in the way of the item list. */
    override fun hidesEffects() = Boards.place.inSkyBlock && GameHud.hidesEffects

    override fun hasLineShadow() = !GameHud.isFlat

    override fun titleSize() = WorldRenderTweaks.titles()

    override fun tooltipRoom(screenHeight: Int) = TallTooltip.room(screenHeight)

    override fun tooltipSize(room: Int, height: Int) = TallTooltip.size(room, height)

    override fun tooltipTop(room: Int, height: Int, y: Int) = TallTooltip.place(room, height, y)

    override fun tooltipWheel(by: Double) = TallTooltip.wheel(by)

    override fun listScrolls() = TallTooltip.giveWay()

    override fun tooltipDraws(
        graphics: GuiGraphicsExtractor,
        lines: List<ClientTooltipComponent>,
        positioner: ClientTooltipPositioner,
        x: Int,
        y: Int,
    ) = TallTooltip.draw(graphics, lines, positioner, x, y)

    /** A text that floats in the world is as a name tag. */
    override fun hides(entity: Entity) =
        WorldRenderTweaks.hides(entity) || (entity is Display.TextDisplay && VanillaHud.isPageOpen)

    override fun hides(particle: ParticleOptions) = WorldRenderTweaks.hides(particle)

    override fun mutes(sound: SoundInstance) = WorldRenderTweaks.mutes(sound)

    override fun loudness(sound: SoundInstance) = WorldRenderTweaks.loudness(sound)

    override fun light() = WorldRenderTweaks.light()

    override fun skyTime() = WorldRenderTweaks.skyTime()

    override fun clearFluids() = WorldRenderTweaks.isClear()

    override fun fire() = WorldRenderTweaks.fire()

    override fun view(now: CameraType, next: CameraType) = WorldRenderTweaks.view(now, next)

    override fun hand() = WorldRenderTweaks.hand

    override fun swing(partialTicks: Float) = WorldRenderTweaks.swing(partialTicks)

    override fun outline() = WorldRenderTweaks.outline

    override fun nameSize() = WorldRenderTweaks.nameSize()

    /** One below a page of ours would shine through its texts. */
    override fun nameTag(entity: Entity, state: EntityRenderState) {
        val at = state.nameTagAttachment ?: return
        state.nameTagAttachment = if (VanillaHud.isPageOpen) null else NameTags.place(entity, at)
        OwnPet.show(entity, state)
    }

    /** The picture of you on a page is drawn without [nameTag]. */
    override fun showsOwnName() = WorldRenderTweaks.hasOwnName && !VanillaHud.isPageOpen

    override fun ownSize() = WorldRenderTweaks.ownSize()

    override fun body(entity: Entity, state: EntityRenderState) = TintedMobs.extract(entity, state)
}
