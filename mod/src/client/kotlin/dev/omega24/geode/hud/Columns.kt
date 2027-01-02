package dev.omega24.geode.hud

import dev.omega24.geode.core.Scope
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.util.Util
import kotlin.math.ceil

/** One part of the HUD, and how it gives way now. */
internal class PlacedPart(val part: HudPart, val scope: Scope) {
    var isShown = false
    var isSample = false

    /** Its made-up values, while it shows those. */
    var sample: CardRows? = null

    /** How many steps it gives way now. */
    var step = 0
    var scale = 1f

    /** In screen units, as all that follows. */
    var width = 0
    var height = 0

    /** The largest that it was in its place, for a part that you placed. */
    var mostWidth = 0
    var mostHeight = 0
    var wish: HudPositions.Wish? = null
    var room: ScreenRectangle? = null

    /** Where it stands in its place in the game; the same one until something moves it. */
    var home: ScreenRectangle? = null

    /** In the middle a part keeps the width of its longest numbers, so that they move nothing. In its own pixels. */
    private val isHeld = part.home == Zone.MIDDLE
    private var longest = 0
    private var steps = listOf(Step(false, 0))
    private var canShrink = false
    private var forms = 0

    var isNested = false

    /** For which size its column was worked out. */
    private var laidWidth = 0
    private var laidHeight = 0

    val last get() = steps.size - 1

    fun look(canShow: Boolean, guiScale: Int) {
        isShown = canShow && !Behind.hides(part) && part.visible
        isSample = canShow && !isShown && EditedHud.sample(part)
        if (isShown) measure(guiScale)
        sample = if (isSample) Samples.card(part) else null
        sample?.let {
            scale = part.layout.scale(guiScale)
            width = ceil((it.width + 2 * Space.EDGE) * scale).toInt()
            height = ceil((it.height + 2 * Space.EDGE) * scale).toInt()
        }
        // One that ran out while you drag it stays as large as you saw it last.
        if (isSample && width == 0) width = SAMPLE_WIDTH
        if (isSample && height == 0) height = SAMPLE_HEIGHT
    }

    fun measure(guiScale: Int) {
        val part = part
        val layout = part.layout
        val now = if (layout.way?.value == ShrinkStep.SMALLER.word) 0 else part.forms
        if (now != forms || layout.canShrink != canShrink) {
            forms = now
            canShrink = layout.canShrink
            steps = HudSpace.steps(canShrink, forms)
        }
        val step = steps[step.coerceAtMost(last)]
        part.form = step.form
        val large = layout.scale(guiScale)
        scale = if (step.isSmall) HudSpace.small(large, guiScale) else large
        width = ceil(own() * scale).toInt()
        height = ceil(part.fullHeight * scale).toInt()
    }

    fun own(): Int {
        if (!isHeld) return part.fullWidth
        longest = maxOf(longest, part.fullWidth)
        return longest
    }

    val isResized get() = width != laidWidth || height != laidHeight

    fun laid() {
        laidWidth = width
        laidHeight = height
    }

    fun forget() {
        step = 0
        longest = 0
        mostWidth = 0
        mostHeight = 0
    }
}

/** What a column has to go around, and from where to where it goes. */
internal class Around(
    val guiScale: Int,
    val span: IntRange,
    /** How wide a part may be. */
    val width: Int,
    val taken: Collection<ScreenRectangle>,
    /** Where a part stands from the left. */
    val x: (PlacedPart) -> Int,
    /** Whether a part leaves the others the room that they need beside it. */
    val leaves: (PlacedPart) -> Boolean,
)

/** One column as it was worked out last. That is done again only when a size changes, or what it goes around. */
internal class Column(private val zone: Zone) {
    var entries = emptyList<PlacedPart>()
    var rooms = emptyList<ScreenRectangle?>()

    /** Since when its parts have no room with fewer steps, and when that was looked at. */
    var since = 0L
    var looked = 0L

    /** Whether nothing else pushes them aside. */
    var isStrict = true

    /** Whether it is time to see if there is more room again. */
    fun waits(now: Long) = now - looked >= LOOK_MS && (!isStrict || entries.any { it.step > 0 })

    /** Works out where the parts of [new] stand. True when that is not as before. */
    fun work(new: List<PlacedPart>, around: Around): Boolean {
        entries = new
        if (new.isNotEmpty()) fit(around)
        val rooms = lay(around, isLast = true)
        for (entry in new) entry.laid()
        val isMoved = rooms != this.rooms
        this.rooms = rooms
        return isMoved
    }

    /**
     * How much each part of a column gives way. More at once, when it does not fit; less only after there was room for
     * [CALM_MS], so a line that comes and goes does not change the size of all others each time.
     */
    private fun fit(around: Around) {
        val now = Util.getMillis()
        val stands = stands(around, isStrict)
        if (stands && !waits(now)) return
        looked = now
        val before = entries.map { it.step }
        val new = choose(around)
        if (stands && new.sum() < before.sum() && now - since < CALM_MS) {
            entries.forEachIndexed { i, entry -> entry.step = before[i] }
        } else {
            since = now
        }
        for (entry in entries) if (entry.isShown) entry.measure(around.guiScale)
    }

    private fun choose(around: Around): List<Int> {
        val last = entries.map { if (it.isShown) it.last else 0 }

        fun stand(steps: List<Int>): Boolean {
            entries.forEachIndexed { i, entry ->
                entry.step = steps[i]
                if (entry.isShown) entry.measure(around.guiScale)
            }
            return stands(around, isStrict)
        }
        for (strict in listOf(true, false)) {
            isStrict = strict
            val steps = HudSpace.choose(last) { stand(it) }
            if (stand(steps)) return steps
        }
        return last
    }

    /** Whether all fits as it is now. When [isStrict] nothing else may push it aside either. */
    private fun stands(around: Around, isStrict: Boolean) =
        entries.all { it.width <= around.width && around.leaves(it) } &&
            lay(around, isLast = false, isStrict).none { it == null }

    /**
     * Where the parts of a column stand, each beside what is there already; null for one that has no room. At the end,
     * when [isLast], a list may be cut to the room that is left, and a call is shown whatever is there.
     */
    private fun lay(around: Around, isLast: Boolean, isStrict: Boolean = false): List<ScreenRectangle?> {
        val span = around.span
        val isUpward = zone in UPWARD
        var y = if (isUpward) span.last else span.first
        // Nearly always nothing is in its way.
        val others = around.taken.toMutableList()
        return entries.map { entry ->
            val width = entry.width
            val room = (if (isUpward) y - span.first else span.last - y).coerceAtLeast(0)
            val top = if (isUpward) y - entry.height else y
            val want = ScreenRectangle(around.x(entry), top, width, entry.height)
            entry.part.across = (around.width / entry.scale).toInt() - 2 * entry.part.beyond
            val least = if (!isLast) {
                want.height()
            } else {
                entry.part.least?.let { minOf(want.height(), ceil(it * entry.scale).toInt()) } ?: want.height()
            }
            val isFree = entry.height <= room && others.none(want::overlaps)
            val chat = ScreenRectangle(0, y - ChatBox.usualHeight, ChatBox.right, ChatBox.usualHeight)
            val isOnChat = isFree && isAboveChat(entry) && chat.overlaps(want)
            val at = if (isOnChat) {
                HudPositions.clear(want, true, span.first, y, want.height(), others + chat) ?: want
            } else if (isFree) {
                want
            } else if (isStrict) {
                null
            } else if (isUpward) {
                HudPositions.clear(want, true, span.first, y, least, others)
            } else {
                HudPositions.clear(want, false, y, span.last, least, others)
                    // The middle of the screen has room on both sides.
                    ?: if (zone == Zone.ALERT) HudPositions.clear(want, true, Hud.MARGIN, y, least, others) else null
            } ?: want.takeIf { isLast && entry.part.kind == PartKind.CALL }?.let(ZoneColumns::headline)
            if (at != null) {
                others += at
                if (!isOnChat) y = if (isUpward) at.top() - GAP else at.bottom() + GAP
            }
            at
        }
    }

    /** What comes and goes in the middle stands above the lines of the chat, as long as there is room. */
    private fun isAboveChat(entry: PlacedPart) =
        zone == Zone.MIDDLE && ChatBox.isOurs && entry.part.kind == PartKind.PASSING

    private companion object {
        /** How often to look whether parts that gave way have room again, and how long that has to be so. */
        const val LOOK_MS = 500L
        const val CALM_MS = 10_000L
        const val GAP = HudPositions.GAP
        val UPWARD = setOf(Zone.LOW, Zone.MIDDLE, Zone.RIGHT)
    }
}

/** The frame of a part that was never seen. */
private const val SAMPLE_WIDTH = 120
private const val SAMPLE_HEIGHT = 18
