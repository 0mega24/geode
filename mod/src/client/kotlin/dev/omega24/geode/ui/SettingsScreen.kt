package dev.omega24.geode.ui

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingGroup
import dev.omega24.geode.core.SettingPlace
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.core.SettingTopic
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageButton
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.PageFoot
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.SideCard
import dev.omega24.geode.ui.components.Sides
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.Window
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.controls
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.fold
import dev.omega24.geode.ui.components.head
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.link
import dev.omega24.geode.ui.components.named
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.wanted
import dev.omega24.geode.ui.options.OptionList
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/**
 * The settings in the order of [SettingPlaces]. Home is your own HUD and the topics, a topic is a list of groups that
 * open in place, and what you type is found wherever it stands. [parent] comes back after it.
 */
class SettingsScreen(private val parent: Screen? = null) :
    CanvasScreen("Geode"),
    CoversHud {
    private val options = OptionList()
    private val search =
        EditBox(Minecraft.getInstance().font, 0, 0, 10, 9, Component.literal("Search settings")).apply {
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

    /** Where all of it stands. */
    val place get() = page.place

    /** Where the small HUD is on home. */
    val picture get() = page.hole?.let(::small)

    override val hasPicture get() = topic == null && !isSearch && changed == null

    override fun init() = renew()

    /** The game would go on to the next field when the window changes while you write. */
    override fun setInitialFocus() {
        focused = if (options.isWriting) options.writes else search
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
        val buttons = SettingPlaces.topics.map(::button)
        val hasNames = !hasPicture && hasRoomForNames()
        return MenuPage(
            if (hasPicture || hasNames) PageFoot() else PageFoot(buttons),
            WIDE..WIDE,
            Sides(left = SideCard(hasGround = false) { named(buttons) }.takeIf { hasNames }),
            still = StillParts(top = { head() }),
            fit = PageFit(isFull = !hasPicture, isSteady = true),
        ) {
            when {
                isSearch -> results(if (found.isEmpty()) "Nothing found" else "Best matches", found)
                changed != null -> changes(changed.orEmpty())
                topic == null -> home()
                else -> topic(topic)
            }
        }
    }

    /** Without room for the list beside the page the topics are pictures in its foot. */
    private fun hasRoomForNames(): Boolean {
        val room = Hud.limit(width, height)
        val list = SettingPlaces.topics.maxOf { font.width(it.title) } + NAME_EDGES
        return room.height() >= SettingPlaces.topics.size * NAME_HIGH + 2 * Space.APART && room.width() >= list + LEAST
    }

    private fun button(to: SettingTopic) = PageButton(to.picture, to.title, to === topic, { go(to) })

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
        Window { graphics, hole, mouseX, mouseY ->
            hud(graphics, hole, mouseX, mouseY) { part ->
                show(part)
                leaveSearch()
            }
        },
        tiles(),
    )

    /** What is in each topic stands there too, unless that would leave room for only two beside each other. */
    private fun StyledComponents.tiles(): Box {
        fun all(hasNotes: Boolean) = SettingPlaces.topics.map { topic ->
            val words = LineText(topic.title, note = topic.about.takeIf { hasNotes }.orEmpty(), isBelow = hasNotes)
            line(topic.picture, words, press = Press { go(topic) })
        }
        return Box(grid(all(true), TILES - 1).need) { grid(all(true), TILES).lay(it) }.or(grid(all(false), TILES))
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
            turn = { info?.let { Modules.set(it.module.id, !it.isOn) } },
        ) { if (!open.remove(group)) open += group }.let { if (group === wanted) it.wanted() else it }
        if (!isOpen) return head
        val (more, first) = group.places.partition { it.isMore }
        val inside = listOfNotNull(picture(group)) + about(info, group) +
            (if (group.hasKeys) list(keys()) else places(group, first)) +
            opens(group) + more(group, more) + links(group)
        return if (inside.isEmpty()) head else rows(head, inset(groups(*inside.toTypedArray())))
    }

    /** What is in a closed group. */
    private fun inside(group: SettingGroup) =
        (group.places.filter { it.key != group.module }.mapNotNull(::title) + group.links).distinct()

    /** Null while its module is off and the order has no name for it. */
    private fun title(place: SettingPlace) = setting(place.key)?.let { found ->
        place.name.ifEmpty { found.takeIf { it.key == place.key }?.let(SettingPlaces::title) }
    }

    /** What the group changes on the HUD as it looks at this moment, so you see at once what a setting does. */
    private fun StyledComponents.picture(group: SettingGroup): Box? {
        val parts = group.places
            .map { it.key.substringBefore('.') }
            .distinct()
            .flatMap(Hud::of)
            .filter { it.group === group && it.zone != Zone.OVER && it.isSeen }
        return if (parts.isEmpty()) null else sight(parts)
    }

    /** What the name of a module does not say, and why it does nothing. */
    private fun StyledComponents.about(info: Modules.Info?, group: SettingGroup) = listOfNotNull(
        info?.error?.let { "§cCrashed: $it" },
        info
            ?.module
            ?.help
            ?.takeIf { it.isNotEmpty() }
            ?.let { "§7$it" },
        "§8Turn on for ${named(group.places).joinToString()}".takeIf { info?.isOn == false },
    ).map { text(it, isSmall = true) }

    /** The rows of [places], and a card with a switch for each module that is off and has made none. */
    private fun StyledComponents.places(group: SettingGroup, places: List<SettingPlace>): List<Box> {
        val (here, away) = places
            .filter { it.key != group.module && setting(it.key) != null }
            .partition { setting(it.key)?.key == it.key }
        val sleeping = away.groupBy { it.key.substringBefore('.') }.filterKeys { it != group.module }
        return list(here.mapNotNull { setting(it.key) }) + sleeping.mapNotNull { (id, all) -> sleeping(id, all) }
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
            controls({ options.height(all, it) }) { clicks, wide -> with(options) { draw(clicks, all, 0, 0, wide) } }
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
        val to = group.links.mapNotNull { title -> SettingPlaces.find { it.title == title } }
        if (to.isEmpty()) return emptyList()
        val links = to.map { (topic, other) -> link("${topic.title}: ${other.title}") { go(topic, other) } }
        return listOf(flow(listOf(text("§8See also", isSmall = true)) + links))
    }

    private fun StyledComponents.results(title: String, keys: List<String>, isBack: Boolean = false): Box {
        val settings = keys.mapNotNull { key -> setting(key)?.let { key to it } }.distinctBy { it.second }
        return groups(text(title), rows(settings.map { plate(result(it.first, it.second, isBack)) }))
    }

    private fun StyledComponents.changes(keys: List<String>) =
        results(if (keys.isEmpty()) "Nothing changed" else "Changed by you", keys, isBack = true)

    /** The row itself, and where it stands. */
    private fun StyledComponents.result(key: String, setting: Setting<*>, isBack: Boolean): Box {
        val place = SettingPlaces.of(key)
        val (topic, group) = SettingPlaces.find { it.title == place?.group } ?: return list(listOf(setting)).first()

        fun go() = go(topic, group).also { if (place?.isMore == true) openMore += group }
        val isNamed = group.module == setting.key
        val path = link(if (isNamed) "All its settings" else "${topic.title}: ${group.title}", ::go)
        val back = link(if (asks === setting) "§cSure?" else "Reset") { reset(setting) }
        // A long one would push the others off the page.
        val isLong = setting.kind is ListSetting || setting.kind is Kind.Order
        val own = when {
            setting.key != key -> listOfNotNull(place?.let { sleeping(setting.key, listOf(it)) })
            isLong -> listOf(link("§f${SettingPlaces.title(setting)} §7click to open", ::go))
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

    /**
     * The one with this [key], or the switch of its module while that does not run and has made none. Null for one that
     * a running module has not made: few players have it.
     */
    private fun setting(key: String): Setting<*>? {
        val info = infos.firstOrNull { it.module.id == key.substringBefore('.') } ?: return null
        val made = info.settings.firstOrNull { it.key == key }
        return made ?: info.switch.takeIf { it.key == key || !info.isOn || info.error != null }
    }

    private fun keys() = infos.flatMap { it.settings }.filter { it.kind is Kind.Key }

    /** The groups whose rows can be on the page now. */
    private fun shown() =
        if (isSearch || changed != null) emptyList() else topic?.groups.orEmpty().filter { it in open }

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
        /** In pixels of the game, with the list of topics. */
        private const val WIDE = 600

        /** What the page needs beside its list, how high a name in that is, and what it has beside its letters. */
        private const val LEAST = 352
        private const val NAME_HIGH = 20
        private const val NAME_EDGES = 26

        private const val TILES = 4

        /** Where a row that you hold moves the page, and how far. */
        private const val EDGE = 40
        private const val STEP = 0.3

        /** All of it stays while the game runs, so you come back to where you were. Null is home. */
        private var topic: SettingTopic? = null
        private val open = mutableSetOf<SettingGroup>()
        private val openMore = mutableSetOf<SettingGroup>()

        /** Where the page goes when it is laid out next. */
        private var wanted: SettingGroup? = null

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
            val (topic, group) = SettingPlaces.find { it.title == place.group } ?: return
            show(topic, group)
            if (place.isMore) openMore += group
        }

        /** The same for a part of the HUD. */
        fun show(part: HudPart) {
            val (topic, group) = SettingPlaces.find { it === part.group } ?: return
            show(topic, group)
        }
    }
}
