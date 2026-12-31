package dev.omega24.geode.ui

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.GeodeTextures
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.row
import dev.omega24.geode.hud.short
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** Three columns: the pages, the modules of a page with their switches, and the settings of the one you picked. */
class SettingsScreen :
    CanvasScreen("Geode"),
    CoversHud {
    private val options = OptionList(clicks)
    private val listScroll = Scroll()
    private val optionScroll = Scroll()
    private lateinit var search: EditBox

    private val icons =
        ICONS.mapValues { (page, item) -> GeodeTextures.icon("page_${page.name.lowercase()}", item) }

    /** Shows only what is not as Geode comes. */
    private var onlyChanged = false
    private var moved = 0L

    private var asked = "" to emptyList<Module>()
    private var best = emptyList<String>()

    /** How high the settings of the module are. */
    private var long = 0

    private class Scroll {
        var at = 0

        fun fit(content: Int, room: Int) {
            at = at.coerceIn(0, (content - room).coerceAtLeast(0))
        }
    }

    private val side by lazy { SettingsPage.entries.maxOf { font.width(it.title) } + 34 }
    private val panelWidth get() = minOf(width - 2 * EDGE, WIDEST)
    private val left get() = (width - panelWidth) / 2
    private val bottom get() = height - EDGE - 18
    private val listX get() = left + side + 6
    private val listWidth get() = (panelWidth - side) * 2 / 5
    private val optionX get() = listX + listWidth + 14
    private val optionWidth get() = left + panelWidth - 10 - optionX
    private val isSearch get() = onlyChanged || search.value.isNotBlank()

    override fun init() {
        val old = if (::search.isInitialized) search.value else ""
        val room = left + panelWidth - 176 - listX
        search = EditBox(font, listX, EDGE + 8, room, 16, Component.literal("Find a setting"))
        search.setHint(Component.literal("Find a setting"))
        search.value = old
        search.setResponder { listScroll.at = 0 }
        addRenderableWidget(search)
        addRenderableWidget(options.field)
    }

    /** The game would go on to the next field when the window changes while you write. */
    override fun setInitialFocus() = setInitialFocus(if (options.isWriting) options.field else search)

    override fun Canvas.draw() {
        at(left.toFloat(), EDGE.toFloat()) { tile(panelWidth, bottom - EDGE, Theme.panel) }
        at(left + 8f, EDGE + 8f, 2f) { text("Geode", 0, 0) }
        val right = left + panelWidth
        button("Changed", right - 168, EDGE + 8, 56, 16, onlyChanged) {
            onlyChanged = !onlyChanged
            listScroll.at = 0
        }
        button("Move HUD", right - 110, EDGE + 8, 58, 16) { minecraft.gui.setScreen(HudEditor(this@SettingsScreen)) }
        button("Done", right - 50, EDGE + 8, 42, 16) { onClose() }
        pages()
        for (x in listOf(listX - 7, optionX - 8)) fill(x, TOP, 1, bottom - TOP - 6, Theme.cardEdge)

        val modules = Modules.all()
        val best = best(modules)
        val found = modules.mapNotNull { find(it, best) }.sortedBy { (info) ->
            best.map { it.substringBefore('.') }.indexOf(info.module.id).let { if (it < 0) best.size else it }
        }
        val chosen = found.firstOrNull { it.first.module.id == module }
            ?: found.firstOrNull { it.first.isOn }
            ?: found.firstOrNull()
        clipped(listX, listWidth) { list(found.map { it.first }, chosen?.first) }
        if (chosen == null) {
            val text = if (search.value.isBlank()) "Nothing is changed" else "Nothing found"
            text(text, listX, TOP + 5, Theme.quiet)
        } else {
            clipped(optionX, optionWidth) { details(chosen.first, chosen.second) }
            // How far down you are, when it is longer than the page.
            val room = bottom - 4 - TOP
            if (long > room) {
                fill(right - 6, TOP, 1, room, Theme.meter)
                fill(right - 6, TOP + optionScroll.at * room / long, 1, room * room / long, Theme.quiet)
            }
        }
    }

    private inline fun Canvas.clipped(x: Int, width: Int, draw: () -> Unit) {
        graphics.enableScissor(x - 3, TOP, x + width + 3, bottom - 4)
        draw()
        graphics.disableScissor()
    }

    private fun Canvas.pages() {
        val used = Modules.all().groupBy { it.module.page }
        var y = TOP
        for (p in SettingsPage.entries.filter { it in used }) {
            val isChosen = p == page && !isSearch
            if (isChosen) {
                fill(left + 6, y, side - 12, 14, Theme.selected)
                fill(left + 6, y, 1, 14, Theme.accent)
            }
            at(left + 10f, y + 1f, 0.75f) { graphics.item(icons.getValue(p), 0, 0) }
            val isLit = isChosen || over(left + 6, y, side - 12, 14)
            text(p.title, left + 25, y + 3, if (isLit) Theme.text else Theme.quiet)
            spot(left + 6, y, side - 12, 14) {
                page = p
                module = ""
                listScroll.at = 0
                optionScroll.at = 0
                search.value = ""
                onlyChanged = false
            }
            y += 15
        }
        // In a small window the last pages stand there.
        if (y > bottom - 14) return
        text(font.short(ScreenTextReader.version, side - 14), left + 10, bottom - 13, Theme.dark)
    }

    /** The keys that fit what you typed. They stay until you type more, or a module comes or goes. */
    private fun best(modules: List<Modules.Info>): List<String> {
        if (!isSearch) return emptyList()
        val now = search.value to modules.filter { it.isOn }.map { it.module }
        if (asked != now) {
            asked = now
            best = SettingPlaces.search(search.value, titles(modules))
        }
        return best
    }

    private fun titles(modules: List<Modules.Info>) = modules
        .flatMap { info -> listOf(info.module.id to info.module.title) + info.settings.map { it.key to it.title } }
        .toMap()

    /** With all settings when the module itself is meant, else only with the [best] and those that have your words. */
    private fun find(info: Modules.Info, best: List<String>): Pair<Modules.Info, List<Setting<*>>>? {
        if (!isSearch) return info.takeIf { it.module.page == page }?.let { it to it.settings }
        val words = search.value.trim().split(' ')

        fun fits(vararg texts: String) = words.all { word -> texts.any { it.contains(word, ignoreCase = true) } }
        val own = arrayOf(info.module.id, info.module.title, info.module.help)
        val isMeant = fits(*own)
        val settings = info.settings.filter {
            (isMeant || it.key in best || fits(*own, it.title, it.name, it.group)) && (!onlyChanged || it.isChanged)
        }
        if (onlyChanged || settings.isNotEmpty()) return (info to settings).takeIf { settings.isNotEmpty() }
        // Its switch is meant, or a setting that comes when it is on.
        val isListed = isMeant || best.any { it.substringBefore('.') == info.module.id }
        return (info to info.settings).takeIf { isListed }
    }

    private fun Canvas.list(found: List<Modules.Info>, chosen: Modules.Info?) {
        listScroll.fit(found.size * ROW, bottom - 4 - TOP)
        found.forEachIndexed { i, info ->
            val y = TOP + i * ROW - listScroll.at
            val id = info.module.id
            at(listX.toFloat(), y.toFloat()) {
                row(listWidth, ROW - 2, info === chosen || over(listX, y, listWidth, ROW - 2))
            }
            val color = when {
                info.error != null -> Theme.red
                info.isOn -> Theme.text
                else -> Theme.quiet
            }
            text(font.short(info.module.title, listWidth - 34), listX + 6, y + 5, color)
            toggle(listX + listWidth - 26, y + 5, info.isOn)
            spot(listX, y, listWidth - 30, ROW - 2) {
                module = id
                optionScroll.at = 0
            }
            spot(listX + listWidth - 30, y, 30, ROW - 2) {
                module = id
                Modules.set(id, !info.isOn)
            }
        }
    }

    private fun Canvas.details(info: Modules.Info, settings: List<Setting<*>>) {
        val width = optionWidth
        if (options.isMoving) follow()
        val before = optionScroll.at
        var y = TOP + 3 - before
        val open = info.module.screen?.takeIf { info.isOn && info.error == null }
        text(font.short(info.module.title, width - if (open == null) 0 else 48), optionX, y, Theme.title)
        if (open != null) {
            button("Open", optionX + width - 40, y - 3, 40, 14) { minecraft.gui.setScreen(open(this@SettingsScreen)) }
        }
        y += 14
        val help = info.error?.let { "It stopped: $it" } ?: info.module.help
        for (line in font.split(Component.literal(help), width)) {
            text(line, optionX, y, if (info.error == null) Theme.quiet else Theme.red)
            y += 10
        }
        if (!info.isOn) text("Switch it on for its settings", optionX, y, Theme.dark)
        y = picture(info.module.id, y) + 4
        options.draw(this, info.module.id, settings, optionX, y, width)
        optionScroll.at += options.way(TOP, bottom - 4)
        y += options.height(settings, width)
        long = y + before - TOP
        optionScroll.fit(long, bottom - 4 - TOP)
    }

    /** A row that you hold at the edge of a long page takes the page along. */
    private fun follow() {
        val now = Util.getMillis()
        if (now - moved < STEP_MS) return
        moved = now
        if (mouseY < TOP + ROW) optionScroll.at -= STEP
        if (mouseY > bottom - 4 - ROW) optionScroll.at += STEP
    }

    /** What the module draws on the HUD at this moment, so you see at once what a setting does. */
    private fun Canvas.picture(id: String, y: Int): Int {
        val part = Hud.of(id).firstOrNull { it.zone != Zone.OVER && it.zone != Zone.STRIP && it.visible } ?: return y
        if (part.width <= 0 || part.height <= 0) return y
        val scale = minOf(1f, (optionWidth - 12f) / part.fullWidth, SIGHT / part.fullHeight)
        val height = (part.fullHeight * scale).toInt() + 12
        at(optionX.toFloat(), y + 2f) { tile(optionWidth, height, Theme.slot, cut = 1) }
        at(optionX + (optionWidth - part.fullWidth * scale) / 2, y + 8f, scale) { part(part) }
        return y + height + 4
    }

    override fun removed() {
        options.stopWriting()
        super.removed()
    }

    override fun reaches(x: Int, y: Int) = x < listX - 7 || y < TOP || y < bottom - 4

    override fun keyPressed(event: KeyEvent) = options.keyPressed(event) || super.keyPressed(event)

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean) =
        options.mouseClicked(event) || super.mouseClicked(event, isDouble)

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        options.mouseReleased()
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        (if (x < optionX - 8) listScroll else optionScroll).at -= (amount * 20).toInt()
        return true
    }

    companion object {
        private const val EDGE = 5
        private const val WIDEST = 620
        private const val TOP = EDGE + 30
        private const val ROW = 20
        private const val SIGHT = 90f

        /** How far and how often the page goes on under a row that you hold. */
        private const val STEP = 3
        private const val STEP_MS = 16

        /** Both stay while the game runs, so you come back to where you were. */
        var page = SettingsPage.HUD
        var module = ""

        // Items of the game until the pack has a picture.
        private val ICONS by lazy {
            mapOf(
                SettingsPage.HUD to Items.ITEM_FRAME,
                SettingsPage.LOOK to Items.SPYGLASS,
                SettingsPage.WORLD to Items.GRASS_BLOCK,
                SettingsPage.ITEMS to Items.CHEST,
                SettingsPage.CHAT to Items.WRITABLE_BOOK,
                SettingsPage.KEYS to Items.REPEATER,
                SettingsPage.ALERTS to Items.BELL,
                SettingsPage.TRACKERS to Items.RABBIT_FOOT,
                SettingsPage.WAYPOINTS to Items.COMPASS,
                SettingsPage.MINING to Items.DIAMOND_PICKAXE,
                SettingsPage.FARMING to Items.WHEAT,
                SettingsPage.FISHING to Items.FISHING_ROD,
                SettingsPage.FOREST to Items.OAK_SAPLING,
                SettingsPage.COMBAT to Items.IRON_SWORD,
                SettingsPage.DUNGEONS to Items.WITHER_SKELETON_SKULL,
                SettingsPage.RIFT to Items.ENDER_EYE,
                SettingsPage.SYSTEM to Items.COMPARATOR,
            ).mapValues { ItemStack(it.value) }
        }
    }
}
