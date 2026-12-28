package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Setting
import dev.omega24.geode.game.Stats
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.darker
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** All modules by page, each with its switch and, while it is on, its settings. There is no second place for any of them. */
class SettingsScreen :
    CanvasScreen("Geode"),
    CoversHud {
    private var scroll = 0
    private var waitsFor: Setting<*>? = null
    private var contentHeight = 0
    private lateinit var search: EditBox

    private val side by lazy { Page.entries.maxOf { font.width(it.title) } + 34 }
    private val panelWidth get() = minOf(width - 2 * EDGE, WIDEST)
    private val bottom get() = height - EDGE - 18
    private val listX get() = EDGE + side + 8
    private val listWidth get() = EDGE + panelWidth - listX - 8

    override fun init() {
        val old = if (::search.isInitialized) search.value else ""
        search = EditBox(font, listX, EDGE + 8, listWidth - 100, 16, Component.literal("Find a setting"))
        search.setHint(Component.literal("Find a setting"))
        search.value = old
        search.setResponder { scroll = 0 }
        addRenderableWidget(search)
        setInitialFocus(search)
    }

    override fun Canvas.draw() {
        at(EDGE.toFloat(), EDGE.toFloat()) { tile(panelWidth, bottom - EDGE, Theme.panel) }
        at(EDGE + 8f, EDGE + 8f, 2f) { text("Geode", 0, 0) }
        button("Move HUD", EDGE + panelWidth - 100, EDGE + 8, 50, 16) {
            minecraft.gui.setScreen(HudEditor(this@SettingsScreen))
        }
        button("Done", EDGE + panelWidth - 48, EDGE + 8, 40, 16, false) { onClose() }
        pages()
        fill(listX - 6, EDGE + 30, 1, bottom - EDGE - 36, Theme.cardEdge)
        graphics.enableScissor(listX - 4, LIST_TOP, EDGE + panelWidth - 2, bottom - 4)
        list()
        graphics.disableScissor()
    }

    private fun Canvas.pages() {
        val used = Modules.all().groupBy { it.module.page }
        var y = LIST_TOP
        for (p in Page.entries.filter { it in used }) {
            val chosen = p == page && search.value.isEmpty()
            if (chosen) {
                fill(EDGE + 6, y, side - 10, 14, Theme.selected)
                fill(EDGE + 6, y, 1, 14, Theme.selectedTop)
            }
            at(EDGE + 10f, y + 1f, 0.75f) { graphics.item(ICONS.getValue(p), 0, 0) }
            text(p.title, EDGE + 25, y + 3, if (chosen || over(EDGE + 6, y, side - 10, 14)) Theme.text else Theme.quiet)
            spot(EDGE + 6, y, side - 10, 14) {
                page = p
                scroll = 0
                search.value = ""
            }
            y += 15
        }
        text(Stats.version, EDGE + 10, bottom - 13, Theme.dark)
    }

    private fun Canvas.list() {
        val wanted = search.value.trim()
        val found = Modules.all().filter { info ->
            if (wanted.isEmpty()) {
                info.module.page == page
            } else {
                (listOf(info.module.id, info.module.title, info.module.help) + info.settings.map { it.title })
                    .any { it.contains(wanted, ignoreCase = true) }
            }
        }
        if (found.isEmpty()) text("Nothing is called \"$wanted\"", listX, LIST_TOP + 4, Theme.quiet)
        var y = LIST_TOP - scroll
        for (info in found) y = module(info, y)
        contentHeight = y + scroll - LIST_TOP
        scroll = scroll.coerceIn(0, (contentHeight - (bottom - 4 - LIST_TOP)).coerceAtLeast(0))
    }

    private fun Canvas.module(info: Modules.Info, top: Int): Int {
        val help = info.error?.let { "It stopped: $it" } ?: info.module.help
        val lines = font.split(Component.literal(help), listWidth - 34)
        val head = ROW + (lines.size - 1) * 9
        val height = head + info.settings.sumOf(::height) + if (info.settings.isEmpty()) 0 else 3
        if (info.settings.isNotEmpty()) fill(listX - 3, top - 1, listWidth + 6, height - 3, Theme.selected)
        text(info.module.title, listX, top + 3)
        lines.forEachIndexed { i, line ->
            text(line, listX, top + 13 + i * 9, if (info.error == null) Theme.quiet else Theme.red)
        }
        toggle(listX + listWidth - 22, top + if (lines.isEmpty()) 3 else 7, info.isOn)
        spot(listX, top, listWidth, head - 4) { Modules.set(info.module.id, !info.isOn) }
        info.module.screen?.takeIf { info.isOn && info.error == null }?.let { open ->
            button("Open", listX + listWidth - 66, top + if (lines.isEmpty()) 0 else 3, 38, 16) {
                minecraft.gui.setScreen(open(this@SettingsScreen))
            }
        }
        var y = top + head - 2
        for (setting in info.settings) {
            option(info.module.id, setting, y)
            y += height(setting)
        }
        return top + height
    }

    private fun height(setting: Setting<*>) = if (isTall(setting)) 2 * OPTION else OPTION

    /** Whether the value goes on its own line below the name, because there is no room for both. */
    private fun isTall(setting: Setting<*>) =
        when (val kind = setting.kind) {
            is Kind.Text -> true
            is Kind.Choice -> !isLong(kind) && font.width(setting.title) + 10 + widthOf(kind) > listWidth
            else -> false
        }

    private fun widthOf(kind: Kind.Choice) = kind.choices.sumOf { font.width(it) + 12 }

    /** Too many to stand side by side, such as all colours: then you step through them. */
    private fun isLong(kind: Kind.Choice) = widthOf(kind) > listWidth

    private fun <T : Any> Canvas.option(module: String, setting: Setting<T>, y: Int) {
        text(setting.title, listX + 6, y + 4, Theme.quiet)
        val right = listX + listWidth
        when (val kind = setting.kind) {
            is Kind.Switch -> {
                toggle(right - 22, y + 4, setting.value == true)
                spot(listX, y, listWidth, OPTION) { setting.set(if (setting.value == true) "off" else "on") }
            }

            is Kind.Choice -> {
                if (isLong(kind)) {
                    fun step(by: Int) =
                        setting.set(kind.choices[(kind.choices.indexOf(setting.value) + by).mod(kind.choices.size)])
                    return stepper(right, y, setting.shown, ::step)
                }
                var x = right
                val line = if (isTall(setting)) y + OPTION - 3 else y
                for (choice in kind.choices.asReversed()) {
                    val width = font.width(choice) + 10
                    x -= width + 2
                    button(choice, x, line + 1, width, 14, setting.value == choice) { setting.set(choice) }
                }
            }

            is Kind.Number -> {
                stepper(right, y, setting.shown + kind.unit) { by ->
                    setting.set("${(setting.value as Int + by * kind.step).coerceIn(kind.range)}")
                }
            }

            is Kind.Key -> {
                val name = when {
                    waitsFor === setting -> "press a key"
                    setting.shown.isEmpty() -> "none"
                    else -> InputConstants.getKey(setting.shown).displayName.string
                }
                val width = maxOf(50, font.width(name) + 10)
                button(name, right - width - 2, y + 1, width, 14, waitsFor === setting) { waitsFor = setting }
            }

            is Kind.Text -> {
                val room = listWidth - 6
                val value = font.plainSubstrByWidth(setting.shown.ifEmpty { "write.." }, room - 8)
                // The chat line has history, copy and paste already.
                button(value, right - room - 2, y + OPTION, room, 14, false) {
                    minecraft.gui.setScreen(ChatScreen("/geode $module ${setting.name} ${setting.shown}", false))
                }
            }
        }
    }

    private fun Canvas.stepper(right: Int, y: Int, value: String, step: (Int) -> Unit) {
        button("+", right - 16, y + 1, 14, 14, false) { step(1) }
        text(value, right - 52 - font.width(value) / 2, y + 4)
        button("-", right - 102, y + 1, 14, 14, false) { step(-1) }
    }

    private fun Canvas.toggle(x: Int, y: Int, on: Boolean) {
        fill(x, y + 2, 20, 4, if (on) Theme.defense else Theme.meter)
        fill(x + 1, y + 3, 18, 1, if (on) Theme.green else Theme.dark)
        val knob = if (on) x + 12 else x
        fill(knob, y, 8, 8, if (on) Theme.selectedTop else Theme.dark)
        fill(knob + 3, y + 3, 2, 2, if (on) Theme.defense else darker(Theme.dark))
    }

    override fun reaches(x: Int, y: Int) = x < listX || y < bottom - 4

    /** Escape takes the key away. */
    override fun keyPressed(event: KeyEvent): Boolean {
        val setting = waitsFor ?: return super.keyPressed(event)
        waitsFor = null
        setting.set(if (event.isEscape) "" else InputConstants.getKey(event).name)
        return true
    }

    /** A button of the mouse can be the key; the left one is needed to click here. */
    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        val setting = waitsFor.takeIf { event.button() != InputConstants.MOUSE_BUTTON_LEFT }
            ?: return super.mouseClicked(event, isDouble)
        waitsFor = null
        setting.set(
            InputConstants.Type.MOUSE
                .getOrCreate(event.button())
                .name,
        )
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        scroll -= (amount * 20).toInt()
        return true
    }

    companion object {
        private const val EDGE = 5
        private const val WIDEST = 433
        private const val LIST_TOP = EDGE + 30
        private const val ROW = 27
        private const val OPTION = 17

        /** Stays while the game runs, so you come back to where you were. */
        var page = Page.HUD

        // shortcut: vanilla items until the user has drawn the icons.
        private val ICONS by lazy {
            mapOf(
                Page.HUD to Items.ITEM_FRAME,
                Page.LOOK to Items.SPYGLASS,
                Page.WORLD to Items.GRASS_BLOCK,
                Page.ITEMS to Items.CHEST,
                Page.CHAT to Items.WRITABLE_BOOK,
                Page.KEYS to Items.REPEATER,
                Page.ALERTS to Items.BELL,
                Page.TRACKERS to Items.RABBIT_FOOT,
                Page.WAYPOINTS to Items.COMPASS,
                Page.MINING to Items.DIAMOND_PICKAXE,
                Page.FARMING to Items.WHEAT,
                Page.FISHING to Items.FISHING_ROD,
                Page.FOREST to Items.OAK_SAPLING,
                Page.COMBAT to Items.IRON_SWORD,
                Page.DUNGEONS to Items.WITHER_SKELETON_SKULL,
                Page.RIFT to Items.ENDER_EYE,
                Page.SYSTEM to Items.COMPARATOR,
            ).mapValues { ItemStack(it.value) }
        }
    }
}
