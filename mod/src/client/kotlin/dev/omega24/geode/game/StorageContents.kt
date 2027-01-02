package dev.omega24.geode.game

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.nbt.NbtOps
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.state.properties.ChestType
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.moveTo

/** A page of storage or a chest, as it was when you last had it open. */
class Shelf(
    val kind: StorageKind,
    /** Of the page; 0 for a chest. */
    val number: Int,
    /** One for each slot, also the empty ones. */
    val items: List<ItemStack>,
    /** When, in milliseconds; 0 for a page that you own and have not opened yet. */
    val read: Long,
    val at: BlockPos? = null,
) {
    enum class StorageKind(val title: String) {
        ENDER("Ender Chest"),
        BACKPACK("Backpack"),
        CHEST("Island chest"),
    }

    /** Also the name of its file. */
    val key =
        (listOf(kind.name.lowercase()) + (at?.let { listOf(it.x, it.y, it.z) } ?: listOf(number))).joinToString("_")
    val title get() = if (kind == StorageKind.CHEST) kind.title else "${kind.title} $number"

    /** What you would type to open it. */
    val command get() = when (kind) {
        StorageKind.ENDER -> "/enderchest $number"
        StorageKind.BACKPACK -> "/backpack $number"
        StorageKind.CHEST -> null
    }
    val free get() = items.count { it.isEmpty }
}

/**
 * What you own, for each profile: ender chest, backpacks, chests on your island and sacks. Hypixel shows a page only
 * while you have it open, so each one is remembered then. Reading follows SkyblockAPI's StorageAPI (MIT).
 */
object StorageContents {
    val changed = Signal<Unit>()

    /** Ender chest pages, backpacks, chests. */
    var shelves = emptyList<Shelf>()
        private set

    /** Its folder, see [ProfileFolders]. Empty while it is not known; nothing is saved then. */
    var profile = ""
        private set

    /** The chest that you clicked last, by its lower corner when it is a double one. */
    private var chest: BlockPos? = null

    /** Its other half. What was stored for that when it was a chest of its own would count twice. */
    private var other: BlockPos? = null

    /** What Hypixel calls the profile, and the name that it said with it. */
    private var said = "" to ""
    private var playing = ""
    private val folders by lazy { ProfileFolders(dataDir.resolve("stock")) }
    private var filled = -1
    private var isDirty = false
    private val unsaved = LinkedHashSet<String>()
    private val disk = Executors.newSingleThreadExecutor { Thread(it, "Geode stock").apply { isDaemon = true } }

    /** New code reads the same files, so what is still on its way to the disk must arrive first. */
    fun stop() {
        disk.shutdown()
        if (!disk.awaitTermination(2, TimeUnit.SECONDS)) log.error("The storage was not saved in time")
    }

    internal fun start(scope: Scope) = with(scope) {
        GameEvents.packet.listen {
            if (it is ClientboundContainerSetContentPacket) filled = it.containerId()
            if (it is ClientboundContainerSetContentPacket || it is ClientboundContainerSetSlotPacket) isDirty = true
        }
        // The server says nothing when the game has guessed right what a click does.
        Menus.slotUsed.listen { isDirty = true }
        GameEvents.usedBlock.listen(::click)
        KeepMenuUntilLoaded.start(scope)
        GameEvents.tick.listen(::look)
        Menus.filled.listen { read(it.title, it.slots) }
        ScreenTextReader.tabRead.listen { tab -> tab.section("Profile")?.let { choose(it.value) } }
        Chats.heard.listen { message -> PLAYING.find(message.plain)?.let { choose(it.groupValues[1]) } }
        Chats.heard.listen { message ->
            PROFILE_ID.find(message.plain)?.let {
                said = it.groupValues[1] to playing
                choose(playing)
            }
        }
        Sacks.start(scope)
    }

    /** Tells what is new in the open menu; once in a tick, and before a menu shows for the first time. */
    internal fun look(game: Minecraft) {
        val screen = game.gui.screen() as? AbstractContainerScreen<*>
        val menu = screen?.menu as? ChestMenu
        if (menu == null) {
            save()
            return
        }
        if (!isDirty || filled != menu.containerId || !Boards.place.inSkyBlock) return
        isDirty = false
        Menus.filled.send(FilledMenu(screen.title.plain, List(menu.container.containerSize, menu.container::getItem)))
    }

    private fun read(title: String, slots: List<ItemStack>) {
        page(title)?.let { (kind, number) -> return put(Shelf(kind, number, copy(slots.drop(ROW)), now())) }
        when {
            title == "Storage" -> {
                overview(slots)
            }

            title.endsWith(" Sack") -> {
                Sacks.read(slots)
            }

            title == "Chest" || title == "Large Chest" -> {
                chest?.takeIf { Boards.place.area == ISLAND }?.let {
                    shelves.filter { old -> old.at != null && old.at == other }.forEach(::remove)
                    put(Shelf(Shelf.StorageKind.CHEST, 0, copy(slots), now(), it))
                }
            }
        }
    }

    /** Which page of the storage has this title; null for any other menu. */
    fun page(title: String): Pair<Shelf.StorageKind, Int>? {
        ENDER.find(title)?.let { return Shelf.StorageKind.ENDER to it.groupValues[1].toInt() }
        BACKPACK.find(title)?.let { return Shelf.StorageKind.BACKPACK to it.groupValues[1].toInt() }
        return null
    }

    /** What the open menu with this [title] shows; null for any other menu. */
    internal fun shown(title: String): Shelf? {
        if (title == "Chest" || title == "Large Chest") return shelves.find { it.at != null && it.at == chest }
        return page(title)?.let { (kind, number) -> shelves.find { it.kind == kind && it.number == number } }
    }

    /** The storage menu names all pages, so it also tells which are gone and which are new. */
    private fun overview(slots: List<ItemStack>) {
        val sizes = LinkedHashMap<Pair<Shelf.StorageKind, Int>, Int>()
        for (stack in slots) {
            val name = stack.plainName
            val lore = stack.lore
            ENDER_PAGE.matchEntire(name)?.let {
                if (lore.any { "/enderchest" in it }) {
                    sizes[Shelf.StorageKind.ENDER to it.groupValues[1].toInt()] =
                        ENDER_SIZE
                }
            }
            BACKPACK_SLOT.matchEntire(name)?.let {
                val size = lore.firstNotNullOfOrNull { SIZE.find(it) } ?: return@let
                sizes[Shelf.StorageKind.BACKPACK to it.groupValues[1].toInt()] = size.groupValues[1].toInt()
            }
        }
        // Before the server has filled the menu there is nothing in it, and that says nothing about your pages.
        if (sizes.isEmpty()) return
        shelves.filter { it.at == null && (it.kind to it.number) !in sizes }.forEach { remove(it) }
        for ((page, size) in sizes) {
            val old = shelves.firstOrNull { it.kind == page.first && it.number == page.second }
            if (old == null || old.items.size != size) {
                put(Shelf(page.first, page.second, List(size) { ItemStack.EMPTY }, 0))
            }
        }
    }

    /** Forgets chests that you took away. Only what is near can be seen. */
    fun tidy() {
        val level = Minecraft.getInstance().level ?: return
        if (Boards.place.area != ISLAND) return
        shelves
            .filter { it.at != null && level.isLoaded(it.at) && level.getBlockState(it.at).block !is ChestBlock }
            .forEach { remove(it) }
    }

    private fun put(shelf: Shelf) {
        val old = shelves.firstOrNull { it.key == shelf.key }
        if (old != null && old.read > 0 && isSame(old.items, shelf.items)) return
        shelves = (shelves - setOfNotNull(old) + shelf).sortedWith(ORDER)
        unsaved += shelf.key
        changed.send(Unit)
    }

    private fun remove(shelf: Shelf) {
        shelves = shelves - shelf
        unsaved -= shelf.key
        if (profile.isNotEmpty()) {
            folder(profile).let {
                disk.execute { it.resolve("${shelf.key}.nbt").deleteIfExists() }
            }
        }
        changed.send(Unit)
    }

    private fun isSame(a: List<ItemStack>, b: List<ItemStack>) =
        a.size == b.size && a.indices.all { ItemStack.matches(a[it], b[it]) }

    private fun copy(slots: List<ItemStack>) = slots.map { it.copy() }

    private fun now() = Dates.now()

    private fun click(at: BlockPos) {
        val state = Minecraft
            .getInstance()
            .level
            ?.getBlockState(at)
            ?.takeIf { it.block is ChestBlock }
        val half = state
            ?.takeIf { it.getValue(ChestBlock.TYPE) != ChestType.SINGLE }
            ?.let { ChestBlock.getConnectedBlockPos(at, it) }
        chest = state?.let { minOf(at, half ?: at) }
        other = half?.let { maxOf(at, it) }
    }

    private fun folder(profile: String) = dataDir.resolve("stock").resolve(profile)

    private val account get() = Minecraft
        .getInstance()
        .user.profileId
        .toString()

    /** The folder of each profile of this account that you have played with Geode. */
    fun profiles(): Map<String, Path> = folders.all(account).mapValues { folder(it.value) }

    /** The same for one that you may not have played on this PC yet. */
    fun folderOf(name: String): Path = folder(folders.of(name, account, null))

    /** [name] may have signs behind it, such as `Coconut ♲` or `Coconut (Co-op)`. */
    private fun choose(text: String) {
        playing = NAME.find(text.plain)?.value ?: return
        val new = folders.of(playing, account, said.first.takeIf { said.second == playing && it.isNotEmpty() })
        if (new == profile) return
        save()
        // What was read before the name came belongs to it.
        if (profile.isNotEmpty()) {
            shelves = emptyList()
            unsaved.clear()
        }
        profile = new
        Sacks.load(folder(new))
        val registries = Minecraft.getInstance().level?.registryAccess() ?: return
        CompletableFuture
            .supplyAsync({ Perf.work("Loading storage") { load(folder(new), registries) } }, disk)
            .whenCompleteAsync({ found: List<Shelf>?, error: Throwable? ->
                if (error != null) log.error("The storage of {} could not be read", new, error)
                if (found == null || profile != new) return@whenCompleteAsync
                val fresh = shelves.map { it.key }.toSet()
                shelves = (shelves + found.filter { it.key !in fresh }).sortedWith(ORDER)
                changed.send(Unit)
            }, Minecraft.getInstance())
    }

    private fun save() {
        if (unsaved.isEmpty() || profile.isEmpty()) return
        val registries = Minecraft.getInstance().level?.registryAccess() ?: return
        val folder = folder(profile)
        val all = shelves.filter { it.key in unsaved }
        unsaved.clear()
        disk.execute {
            for (shelf in all) {
                try {
                    write(folder.resolve("${shelf.key}.nbt"), shelf, registries)
                } catch (e: Exception) {
                    log.error("{} was not saved", shelf.key, e)
                }
            }
        }
    }

    private fun write(file: Path, shelf: Shelf, registries: HolderLookup.Provider) {
        val ops = registries.createSerializationContext(NbtOps.INSTANCE)
        val items = ListTag()
        shelf.items.forEachIndexed { slot, stack ->
            if (stack.isEmpty) return@forEachIndexed
            val tag = ItemStack.CODEC.encodeStart(ops, stack).getOrThrow() as CompoundTag
            items += tag.apply { putInt("Slot", slot) }
        }
        val tag = CompoundTag().apply {
            putString("kind", shelf.kind.name)
            putInt("number", shelf.number)
            putInt("size", shelf.items.size)
            putLong("read", shelf.read)
            shelf.at?.let { putLong("at", it.asLong()) }
            put("items", items)
        }
        file.parent.createDirectories()
        val part = file.resolveSibling("${file.fileName}.part")
        NbtIo.writeCompressed(tag, part)
        part.moveTo(file, overwrite = true)
    }

    private fun load(folder: Path, registries: HolderLookup.Provider): List<Shelf> {
        if (!folder.exists()) return emptyList()
        val ops = registries.createSerializationContext(NbtOps.INSTANCE)
        return folder.listDirectoryEntries().filter { it.extension == "nbt" }.mapNotNull { file ->
            try {
                val tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap())
                val items = MutableList(tag.getIntOr("size", 0)) { ItemStack.EMPTY }
                for (item in tag.getListOrEmpty("items").filterIsInstance<CompoundTag>()) {
                    // An item from an older version of the game may be gone; the others still count.
                    val stack = ItemStack.CODEC.parse(ops, item).resultOrPartial { log.warn("{}: {}", file, it) }
                    stack.ifPresent { items[item.getIntOr("Slot", 0)] = it }
                }
                Shelf(
                    Shelf.StorageKind.valueOf(tag.getStringOr("kind", "")),
                    tag.getIntOr("number", 0),
                    items,
                    tag.getLongOr("read", 0),
                    tag.getLong("at").map(BlockPos::of).orElse(null),
                )
            } catch (e: Exception) {
                log.error("{} could not be read", file, e)
                null
            }
        }
    }

    const val ISLAND = "Your Island"

    /** The buttons above the items of a page. */
    const val ROW = 9
    private const val ENDER_SIZE = 45
    private val ORDER = compareBy<Shelf> { it.kind }.thenBy { it.number }.thenBy { it.key }
    private val ENDER by HypixelValues.pattern("storage.ender_chest_title")
    private val BACKPACK by HypixelValues.pattern("storage.backpack_title")
    private val ENDER_PAGE by HypixelValues.pattern("storage.ender_chest_button")
    private val BACKPACK_SLOT by HypixelValues.pattern("storage.backpack_button")
    private val SIZE by HypixelValues.pattern("storage.size")
    private val PLAYING by HypixelValues.pattern("profile.playing_on")
    private val PROFILE_ID by HypixelValues.pattern("profile.id")
    private val NAME = Regex("""[A-Za-z]+""")
}
