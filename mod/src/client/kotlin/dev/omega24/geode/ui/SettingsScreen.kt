package dev.omega24.geode.ui

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingGroup
import dev.omega24.geode.core.SettingPlace
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.core.SettingTopic
import dev.omega24.geode.game.GeodeTextures
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageButton
import dev.omega24.geode.ui.components.Rail
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.Window
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * The settings in the order of [SettingPlaces]. Home is your own HUD and the topics, a topic is a list of groups that
 * open in place, and what you type is found wherever it stands. [parent] comes back after it.
 */
class SettingsScreen(private val parent: Screen? = null) :
    CanvasScreen("Geode"),
    CoversHud {
    private val options = OptionList()
    private val search = EditBox(Minecraft.getInstance().font, 0, 0, 10, 9, Component.literal("Find a setting")).apply {
        setBordered(false)
        setResponder { find(it) }
    }

    /** The keys that fit what you typed. They stay until you type more. */
    private var found = emptyList<String>()

    /** What was changed when you asked for it. A row stays when it is as it came again, or the next would move there. */
    private var changed: List<String>? = null

    /** The list that you want to have back as it came, and what you wrote goes: it asks once more. */
    private var asks: Setting<*>? = null
    private var infos = Modules.all()
    private var page = page()
    private val isSearch get() = search.value.isNotBlank()

    /** Where the small HUD is on home. */
    val picture get() = page.hole?.let(::screen)

    override val hasPicture get() = topic == null && !isSearch && changed == null

    override fun init() = renew()

    /** The game would go on to the next field when the window changes while you write. */
    override fun setInitialFocus() {
        focused = if (options.isWriting) options.field else search
    }

    override fun onClose() = minecraft.gui.setScreen(parent)

    override fun tick() = renew()

    /** Settings also change by a command or in their file. The page stays where you scrolled it. */
    private fun renew(isElsewhere: Boolean = false) {
        infos = Modules.all()
        options.keep(shown().flatMap(::rows))
        page = page().also { if (!isElsewhere) it.follow(page) }
        page.arrange(font, width, height, minecraft.window.guiScale)
        wanted = null
    }

    private fun find(text: String) {
        changed = null
        val titles = infos.flatMap { info -> (info.settings + info.switch).map { it.key to it.title } }.toMap()
        found = SettingPlaces.search(text, titles)
        renew(isElsewhere = true)
    }

    private fun go(to: SettingTopic?) {
        topic = to
        leaveSearch()
    }

    /** [group] alone is open then, and the page goes there. */
    private fun go(to: SettingTopic, group: SettingGroup) {
        show(to, group)
        leaveSearch()
    }

    private fun leaveSearch() {
        changed = null
        search.value = ""
        renew(isElsewhere = true)
    }

    private fun page(): MenuPage {
        val topic = topic?.takeIf { !isSearch && changed == null }
        val rail = if (hasPicture) Rail() else Rail(pages = SettingPlaces.topics.map(::button), hasNames = true)
        return MenuPage(rail, if (hasPicture) HOME else LIST, top = { head() }, isFull = !hasPicture) {
            when {
                isSearch -> results(if (found.isEmpty()) "Nothing found" else "Best matches", found)
                changed != null -> changes(changed.orEmpty())
                topic == null -> home()
                else -> topic(topic)
            }
        }
    }

    private fun button(to: SettingTopic) = PageButton(icon(to), to.title, to === topic, { go(to) })

    private fun StyledComponents.head() = toolbar(
        listOfNotNull(button("Home") { go(null) }.takeUnless { hasPicture }),
        field(search, "Search settings"),
        listOf(
            button("Changed", isChosen = changed != null) { listChanged() },
            button("Move HUD") { minecraft.gui.setScreen(HudEditor(this@SettingsScreen)) },
            button("Done") { onClose() },
        ),
    )

    private fun listChanged() {
        val isOn = changed == null
        leaveSearch()
        changed = SettingPlaces.all
            .map { it.key }
            .filter { setting(it)?.isChanged == true }
            .takeIf { isOn }
        renew(isElsewhere = true)
    }

    private fun StyledComponents.home() = view(
        text("§7Click what you want to change", isSmall = true),
        Window(::hud),
        tiles(),
    )

    /** What is in each topic stands there too, unless that would leave room for only two beside each other. */
    private fun StyledComponents.tiles(): Box {
        fun all(hasNotes: Boolean) = SettingPlaces.topics.map { topic ->
            line(icon(topic), topic.title, note = topic.about.takeIf { hasNotes }.orEmpty(), isBelow = hasNotes) {
                go(topic)
            }
        }
        return Box(grid(all(true), TILES - 1).need) { grid(all(true), TILES).lay(it) }.or(grid(all(false), TILES))
    }

    /** The largest place in the middle of [hole] with the shape of the window. */
    private fun screen(hole: ScreenRectangle): ScreenRectangle {
        val scale = minOf(hole.width() / width.toFloat(), hole.height() / height.toFloat())
        val (wide, high) = (width * scale).toInt() to (height * scale).toInt()
        val (left, top) = hole.left() + (hole.width() - wide) / 2 to hole.top() + (hole.height() - high) / 2
        return ScreenRectangle(left, top, wide, high)
    }

    /** The real HUD, only smaller. A click on a part leads to its settings. */
    private fun hud(graphics: GuiGraphicsExtractor, at: ScreenRectangle, mouseX: Int, mouseY: Int) {
        val canvas = Canvas(graphics, font, minecraft.window.guiScale, 0f)
        val at = screen(at)
        val scale = at.width() / width.toFloat()
        canvas.at(at.left().toFloat(), at.top().toFloat(), scale) { Hud.picture(graphics) }
        val places = Hud.drawn
            .filterValues { it.width() > 0 && it.height() > 0 }
            .toList()
            .sortedByDescending { (_, place) -> place.width() * place.height() }
            .mapNotNull { (part, place) ->
                val own = ScreenRectangle(
                    at.left() + (place.left() * scale).toInt() - 1,
                    at.top() + (place.top() * scale).toInt() - 1,
                    (place.width() * scale).toInt() + 2,
                    (place.height() * scale).toInt() + 2,
                )
                own.intersection(at)?.let { part to it }
            }
        for ((part, place) in places) {
            spot(place.left(), place.top(), place.width(), place.height()) {
                show(part)
                leaveSearch()
            }
        }
        val (part, place) = places.lastOrNull { (_, place) -> place.containsPoint(mouseX, mouseY) } ?: return
        canvas.at(place.left().toFloat(), place.top().toFloat()) {
            canvas.tile(place.width(), place.height(), Theme.selected, Theme.accent, cut = 1)
        }
        graphics.setTooltipForNextFrame(font, Component.literal(part.title), mouseX, mouseY)
    }

    private fun StyledComponents.topic(topic: SettingTopic): Box {
        val about = if (topic === SettingPlaces.topics.last()) ScreenTextReader.version else topic.about
        val head = rows(text(topic.title), text("§7$about", isSmall = true))
        return groups(head, rows(topic.groups.map { group(it) }))
    }

    private fun StyledComponents.group(group: SettingGroup): Box {
        val info = infos.firstOrNull { it.module.id == group.module }
        val isOpen = group in open
        val head = fold(
            group.title,
            if (isOpen) emptyList() else inside(group),
            info?.isOn,
            isWanted = group === wanted,
            turn = { info?.let { Modules.set(it.module.id, !it.isOn) } },
        ) { if (!open.remove(group)) open += group }
        if (!isOpen) return head
        val (more, first) = group.places.partition { it.isMore }
        val inside = listOfNotNull(picture(group)) + about(info, group) +
            (if (group.hasKeys) list(keys()) else places(group, first)) +
            opens(group) + more(group, more) + links(group)
        return if (inside.isEmpty()) head else rows(head, inset(groups(*inside.toTypedArray())))
    }

    /** What is in a closed group. */
    private fun inside(group: SettingGroup): List<String> {
        if (group.hasKeys) return listOf("Each key in one list")
        val names = group.places.filter { it.key != group.module }.mapNotNull(::title) + group.links
        return names.distinct()
    }

    /** Null while its module is off and the order has no name for it. */
    private fun title(place: SettingPlace) =
        place.name.ifEmpty { setting(place.key)?.takeIf { it.key == place.key }?.let(SettingPlaces::title) }

    /** What the group changes on the HUD as it looks at this moment, so you see at once what a setting does. */
    private fun StyledComponents.picture(group: SettingGroup): Box? {
        val part = group.places
            .map { it.key.substringBefore('.') }
            .distinct()
            .flatMap(Hud::of)
            .firstOrNull { groupOf(it) === group && it.zone != Zone.OVER && it.zone != Zone.STRIP && isSeen(it) }
            ?: return null

        fun scale(wide: Int) = minOf(1f, (wide - 2f * Space.EDGE) / part.fullWidth, SIGHT / part.fullHeight)

        fun high(wide: Int) = (part.fullHeight * scale(wide)).toInt() + 2 * Space.EDGE
        return controls(::high) { _, wide ->
            val scale = scale(wide)
            tile(wide, high(wide), Theme.slot, Theme.accent, cut = 1)
            at((wide - part.fullWidth * scale) / 2, Space.EDGE.toFloat(), scale) { part(part) }
        }
    }

    private fun isSeen(part: HudPart) = part.visible && part.width > 0 && part.height > 0

    /** What the name of a module does not say, and why it does nothing. */
    private fun StyledComponents.about(info: Modules.Info?, group: SettingGroup) = listOfNotNull(
        info?.error?.let { "§cIt stopped: $it" },
        info
            ?.module
            ?.help
            ?.takeIf { it.isNotEmpty() }
            ?.let { "§7$it" },
        "§8Switch it on for ${named(group.places).joinToString()}".takeIf { info?.isOn == false },
    ).map { text(it, isSmall = true) }

    /** The rows of [places], and a card with a switch for each module that is off and has made none. */
    private fun StyledComponents.places(group: SettingGroup, places: List<SettingPlace>): List<Box> {
        val (away, here) = places.filter { it.key != group.module }.partition { setting(it.key)?.key != it.key }
        val sleeping = away.groupBy { it.key.substringBefore('.') }.filterKeys { it != group.module }
        return list(here.mapNotNull { setting(it.key) }) + sleeping.mapNotNull { (id, places) -> sleeping(id, places) }
    }

    /** A module that is off has told us no names, so only those that stand in the order are known. */
    private fun named(places: List<SettingPlace>) =
        places.map { it.name }.filter { it.isNotEmpty() }.ifEmpty { listOf("its settings") }

    /** What you get when you switch the module [id] on. */
    private fun StyledComponents.sleeping(id: String, places: List<SettingPlace>): Box? {
        val info = infos.firstOrNull { it.module.id == id } ?: return null

        fun turn() {
            Modules.set(id, true)
        }
        return fold(SettingPlaces.title(info.switch), named(places), isOn = false, turn = ::turn, click = ::turn)
    }

    private fun StyledComponents.list(settings: List<Setting<*>>) = listOfNotNull(
        settings.distinct().takeIf { it.isNotEmpty() }?.let { all ->
            controls({ options.height(all, it) }) { clicks, wide -> options.draw(this, clicks, all, 0, 0, wide) }
        },
    )

    /** For modules with a screen of their own. */
    private fun StyledComponents.opens(group: SettingGroup) = infos
        .filter { info -> info.isOn && info.error == null && group.places.any { it.key == info.module.id } }
        .mapNotNull { info ->
            info.module.screen?.let { open ->
                button("Open ${info.switch.title}") { minecraft.gui.setScreen(open(this@SettingsScreen)) }
            }
        }

    private fun StyledComponents.more(group: SettingGroup, places: List<SettingPlace>): List<Box> {
        val rows = places(group, places)
        if (rows.isEmpty()) return emptyList()
        val isOpen = group in openMore
        val names = places.mapNotNull(::title).distinct()
        val head =
            fold("More", if (isOpen) emptyList() else names, null) { if (!openMore.remove(group)) openMore += group }
        return listOf(head) + if (isOpen) rows else emptyList()
    }

    private fun StyledComponents.links(group: SettingGroup): List<Box> {
        val to = group.links.mapNotNull { title -> placeOf { it.title == title } }
        if (to.isEmpty()) return emptyList()
        val links = to.map { (topic, group) -> link("${topic.title}: ${group.title}") { go(topic, group) } }
        return listOf(flow(listOf(text("§8See also", isSmall = true)) + links))
    }

    private fun StyledComponents.results(title: String, keys: List<String>, isBack: Boolean = false): Box {
        val settings = keys.mapNotNull { key -> setting(key)?.let { key to it } }.distinctBy { it.second }
        return groups(text(title), rows(settings.map { plate(result(it.first, it.second, isBack)) }))
    }

    private fun StyledComponents.changes(keys: List<String>) =
        results(if (keys.isEmpty()) "Nothing is changed" else "Changed by you", keys, isBack = true)

    /** The row itself, and where it stands. */
    private fun StyledComponents.result(key: String, setting: Setting<*>, isBack: Boolean): Box {
        val place = SettingPlaces.of(key)
        val (topic, group) = placeOf { it.title == place?.group } ?: return list(listOf(setting)).first()

        fun go() = go(topic, group).also { if (place?.isMore == true) openMore += group }
        val isNamed = group.module == setting.key
        val path = link(if (isNamed) "All its settings" else "${topic.title}: ${group.title}", ::go)
        val back = link(if (asks === setting) "§cSure?" else "Reset") { reset(setting) }
        // A long one would push the others off the page.
        val isLong = setting.kind is ListSetting || setting.kind is Kind.Order
        val own = when {
            setting.key != key -> listOfNotNull(place?.let { sleeping(setting.key, listOf(it)) })
            isLong -> listOf(link("§f${SettingPlaces.title(setting)} §7open the list", ::go))
            else -> list(listOf(setting))
        }
        return rows(own + if (isBack && setting.isChanged) ends(path, back) else path)
    }

    private fun reset(setting: Setting<*>) {
        val isWritten = setting.kind is ListSetting || setting.kind is Kind.Text
        if (isWritten && asks !== setting) {
            asks = setting
        } else {
            asks = null
            setting.set("reset")
        }
    }

    /** The one with this [key], or the switch of its module while that is off and has made none. */
    private fun setting(key: String): Setting<*>? {
        val info = infos.firstOrNull { it.module.id == key.substringBefore('.') } ?: return null
        return info.settings.firstOrNull { it.key == key } ?: info.switch
    }

    private fun keys() = infos.flatMap { it.settings }.filter { it.kind is Kind.Key }

    /** The groups whose rows can be on the page now. */
    private fun shown() = when {
        isSearch || changed != null -> emptyList()
        else -> topic?.groups.orEmpty().filter { it in open }
    }

    private fun rows(group: SettingGroup) =
        if (group.hasKeys) keys() else group.places.mapNotNull { setting(it.key) }

    /** A row that you hold at the edge of a long page takes the page along. */
    override fun mouseMoved(x: Double, y: Double) {
        if (options.isMoving) {
            if (y < page.card.top() + EDGE) page.wheel(STEP)
            if (y > page.card.bottom() - EDGE / 2) page.wheel(-STEP)
        }
        super.mouseMoved(x, y)
    }

    override fun Canvas.draw() = page.draw(this, this@SettingsScreen)

    override fun removed() {
        options.stopWriting()
        super.removed()
    }

    override fun keyPressed(event: KeyEvent) =
        (options.keyPressed(event) || super.keyPressed(event)).also { settle() }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean) =
        (options.mouseClicked(event) || super.mouseClicked(event, isDouble)).also { settle() }

    /** Letters go to the search again as soon as no row takes them. */
    private fun settle() {
        if (minecraft.gui.screen() !== this) return
        if (!options.isWriting) focused = search
        renew()
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        options.mouseReleased()
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    companion object {
        /** In pixels of the game. */
        private val HOME = 600..600
        private val LIST = 380..400

        private const val TILES = 4

        /** The highest that a part is on the page of its settings. */
        private const val SIGHT = 90f

        /** Where a row that you hold moves the page, and how far. */
        private const val EDGE = 40
        private const val STEP = 0.3

        /** All of it stays while the game runs, so you come back to where you were. Null is home. */
        private var topic: SettingTopic? = null
        private val open = mutableSetOf<SettingGroup>()
        private val openMore = mutableSetOf<SettingGroup>()

        /** Where the page goes when it is laid out next. */
        private var wanted: SettingGroup? = null

        private fun placeOf(isIt: (SettingGroup) -> Boolean) = SettingPlaces.topics.firstNotNullOfOrNull { topic ->
            topic.groups.firstOrNull(isIt)?.let { topic to it }
        }

        private fun show(to: SettingTopic, group: SettingGroup) {
            topic = to
            open.clear()
            open += group
            wanted = group
        }

        fun home() {
            topic = null
        }

        /** The next screen opens where the setting [key] stands. */
        fun show(key: String) {
            val place = SettingPlaces.of(key) ?: return
            val (topic, group) = placeOf { it.title == place.group } ?: return
            show(topic, group)
            if (place.isMore) openMore += group
        }

        /** The same for a part of the HUD. */
        fun show(part: HudPart) {
            val (topic, group) = placeOf { it === groupOf(part) } ?: return
            show(topic, group)
        }

        private fun groupOf(part: HudPart): SettingGroup? {
            val place = SettingPlaces.of(part.layout.hidden.key) ?: SettingPlaces.of(Hud.owner(part).orEmpty())
            return place?.let { placeOf { it.title == place.group } }?.second
        }

        private fun icon(topic: SettingTopic): ItemStack = icons.getValue(topic.icon)

        /** Our own picture, or an item of the game until there is one. */
        private val icons by lazy {
            mapOf(
                "screen" to ("hud" to Items.ITEM_FRAME),
                "palette" to ("palette" to Items.BRUSH),
                "chest" to ("chest" to Items.CHEST),
                "sword" to ("items" to Items.IRON_SWORD),
                "tag" to ("tag" to Items.NAME_TAG),
                "book" to ("chat" to Items.WRITABLE_BOOK),
                "spyglass" to ("look" to Items.SPYGLASS),
                "pick" to ("mining" to Items.DIAMOND_PICKAXE),
                "rod" to ("fishing" to Items.FISHING_ROD),
                "axe" to ("forest" to Items.IRON_AXE),
                "blade" to ("combat" to Items.DIAMOND_SWORD),
                "bell" to ("alerts" to Items.BELL),
                "clock" to ("trackers" to Items.CLOCK),
                "compass" to ("waypoints" to Items.COMPASS),
                "keys" to ("keys" to Items.REPEATER),
                "geode" to ("system" to Items.AMETHYST_SHARD),
            ).mapValues { (_, both) -> GeodeTextures.icon("page_${both.first}", ItemStack(both.second)) }
        }
    }
}
