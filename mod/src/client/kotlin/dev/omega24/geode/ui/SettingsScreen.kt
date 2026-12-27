package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.darker
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** All modules by page, each with its switch and, while it is on, its settings. There is no second place for any of them. */
class SettingsScreen :
    Screen(Component.literal("Geode")),
    CoversHud {
    private class Spot(val x: Int, val y: Int, val width: Int, val height: Int, val click: () -> Unit) {
        fun has(
            mouseX: Double,
            mouseY: Double,
        ) = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height
    }

    // Filled while drawing, so what you see is always what you can click.
    private val spots = mutableListOf<Spot>()
    private var mouseX = 0
    private var mouseY = 0
    private var scroll = 0
    private var waitsFor: Setting<*>? = null
    private var contentHeight = 0
    private lateinit var search: EditBox

    private val panelWidth get() = minOf(width - 2 * EDGE, WIDEST)
    private val bottom get() = height - EDGE - 18
    private val listX get() = EDGE + SIDE + 8
    private val listWidth get() = EDGE + panelWidth - listX - 8

    override fun init() {
        val old = if (::search.isInitialized) search.value else ""
        search = EditBox(font, listX, EDGE + 8, listWidth - 48, 16, Component.literal("Find a setting"))
        search.setHint(Component.literal("Find a setting"))
        search.value = old
        search.setResponder { scroll = 0 }
        addRenderableWidget(search)
        setInitialFocus(search)
    }

    override fun isPauseScreen() = false

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        spots.clear()
        this.mouseX = mouseX
        this.mouseY = mouseY
        val canvas = Canvas(graphics, font, minecraft.window.guiScale, 0f)
        with(canvas) {
            at(EDGE.toFloat(), EDGE.toFloat()) { tile(panelWidth, bottom - EDGE, Theme.panel) }
            at(EDGE + 8f, EDGE + 8f, 2f) { text("Geode", 0, 0) }
            button("Done", EDGE + panelWidth - 48, EDGE + 8, 40, 16, false) { onClose() }
            pages()
            fill(listX - 6, EDGE + 30, 1, bottom - EDGE - 36, Theme.cardEdge)
            graphics.enableScissor(listX - 4, LIST_TOP, EDGE + panelWidth - 2, bottom - 4)
            list()
            graphics.disableScissor()
        }
    }

    private fun Canvas.pages() {
        val used = Modules.all().groupBy { it.module.page }
        var y = LIST_TOP
        for (p in Page.entries.filter { it in used }) {
            val chosen = p == page && search.value.isEmpty()
            if (chosen) {
                fill(EDGE + 6, y, SIDE - 10, 14, Theme.selected)
                fill(EDGE + 6, y, 1, 14, Theme.selectedTop)
            }
            at(EDGE + 10f, y + 1f, 0.75f) { graphics.item(ICONS.getValue(p), 0, 0) }
            text(p.title, EDGE + 25, y + 3, if (chosen || over(EDGE + 6, y, SIDE - 10, 14)) Theme.text else Theme.quiet)
            spot(EDGE + 6, y, SIDE - 10, 14) {
                page = p
                scroll = 0
                search.value = ""
            }
            y += 15
        }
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
        toggle(listX + listWidth - 22, top + 7, info.isOn)
        spot(listX, top, listWidth, head - 4) { Modules.set(info.module.id, !info.isOn) }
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
            is Kind.Choice -> font.width(setting.title) + 10 + kind.choices.sumOf { font.width(it) + 12 } > listWidth
            else -> false
        }

    private fun <T : Any> Canvas.option(module: String, setting: Setting<T>, y: Int) {
        text(setting.title, listX + 6, y + 4, Theme.quiet)
        val right = listX + listWidth
        when (val kind = setting.kind) {
            is Kind.Switch -> {
                toggle(right - 22, y + 4, setting.value == true)
                spot(listX, y, listWidth, OPTION) { setting.set(if (setting.value == true) "off" else "on") }
            }

            is Kind.Choice -> {
                var x = right
                val line = if (isTall(setting)) y + OPTION - 3 else y
                for (choice in kind.choices.asReversed()) {
                    val width = font.width(choice) + 10
                    x -= width + 2
                    button(choice, x, line + 1, width, 14, setting.value == choice) { setting.set(choice) }
                }
            }

            is Kind.Number -> {
                fun change(by: Int) = setting.set("${(setting.value as Int + by).coerceIn(kind.range)}")
                button("+", right - 16, y + 1, 14, 14, false) { change(kind.step) }
                val value = setting.shown + kind.unit
                text(value, right - 40 - font.width(value) / 2, y + 4)
                button("-", right - 78, y + 1, 14, 14, false) { change(-kind.step) }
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

    private fun Canvas.toggle(x: Int, y: Int, on: Boolean) {
        fill(x, y + 2, 20, 4, if (on) Theme.defense else Theme.meter)
        fill(x + 1, y + 3, 18, 1, if (on) Theme.green else Theme.dark)
        val knob = if (on) x + 12 else x
        fill(knob, y, 8, 8, if (on) Theme.selectedTop else Theme.dark)
        fill(knob + 3, y + 3, 2, 2, if (on) Theme.defense else darker(Theme.dark))
    }

    private fun Canvas.button(
        text: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        chosen: Boolean,
        click: () -> Unit,
    ) {
        val bright = chosen || over(x, y, width, height)
        at(x.toFloat(), y.toFloat()) {
            tile(
                width,
                height,
                if (chosen) Theme.cardEdge else Theme.slot,
                if (bright) Theme.selectedTop else Theme.cardEdge,
                cut = 1,
            )
            text(text, (width - font.width(text) + 1) / 2, (height - 8) / 2, if (bright) Theme.text else Theme.quiet)
        }
        spot(x, y, width, height, click)
    }

    private fun over(x: Int, y: Int, width: Int, height: Int) =
        mouseX in x until x + width && mouseY in y until y + height

    private fun spot(x: Int, y: Int, width: Int, height: Int, click: () -> Unit) {
        spots += Spot(x, y, width, height, click)
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        if (super.mouseClicked(event, isDouble)) return true
        // What was drawn last lies on top. Rows that were scrolled out of the list do not count.
        val spot = spots.lastOrNull { it.has(event.x(), event.y()) } ?: return false
        if (spot.x >= listX && event.y() >= bottom - 4) return false
        minecraft.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
        spot.click()
        return true
    }

    /** Escape takes the key away. */
    override fun keyPressed(event: KeyEvent): Boolean {
        val setting = waitsFor ?: return super.keyPressed(event)
        waitsFor = null
        setting.set(if (event.isEscape) "" else InputConstants.getKey(event).name)
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        scroll -= (amount * 20).toInt()
        return true
    }

    companion object {
        private const val EDGE = 5
        private const val SIDE = 112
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
