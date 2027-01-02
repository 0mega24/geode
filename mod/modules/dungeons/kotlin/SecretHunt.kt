package dev.omega24.geode.module.dungeons

import dev.omega24.geode.data.Hop
import net.minecraft.core.BlockPos

/**
 * The secrets of one room that are left, and which is next. All places are those of the stored room. It hears what the
 * world shows, so what others take counts like your own.
 */
class SecretHunt(val secrets: RoomSecrets) {
    private val done = HashSet<Mark>()
    private val levers = HashMap<Mark, Boolean>()

    /** Those without a way, in the order in which that was found. */
    private val blocked = LinkedHashMap<Int, Hop?>()
    private var last: Int? = null

    val open get() = secrets.numbers.filter { secrets.steps(it).last() !in done }

    /** What is left to do for it, with the place of each in the whole row from 1 on. */
    fun steps(number: Int) = secrets
        .steps(number)
        .mapIndexed { i, mark -> i + 1 to mark }
        .filter { it.second !in done }

    /** You keep the one that you have begun. Else it is the next of the recorded order, or the nearest to [from]. */
    fun next(from: BlockPos): Int? {
        val open = open
        val free = open - blocked.keys
        if (last !in free) {
            last = secrets.order.firstOrNull { it in free }
                ?: free.minByOrNull {
                    secrets
                        .steps(it)
                        .last()
                        .at
                        .distSqr(from)
                }
                ?: blocked.keys.firstOrNull { it in open }
        }
        return last
    }

    /** There is no way to it now, so it comes last. [needs] is what would lead there. */
    fun block(number: Int, needs: Hop?) {
        blocked[number] = needs
    }

    fun isBlocked(number: Int) = number in blocked

    fun needs(number: Int) = blocked[number]

    /** Something changed, so a way may be there now. */
    fun retry(number: Int? = null) {
        if (number == null) blocked.clear() else blocked.remove(number)
    }

    /** Each of these returns the secrets that are taken by it. */
    fun opened(at: BlockPos) = finish(left(Task.CHEST).firstOrNull { it.at == at })

    fun used(at: BlockPos): List<Int> {
        val mark = left(Task.LEVER, Task.WITHER, Task.KEY, Task.MUSHROOM).firstOrNull { it.at == at }
        return finish(mark ?: left(Task.PLACE).firstOrNull { it.at.closerThan(at, BESIDE) })
    }

    fun died(at: BlockPos) = finish(near(Task.BAT, at, BAT))

    fun picked(at: BlockPos) = finish(near(Task.ITEM, at, ITEM))

    /** What stands at a mark now: [isOn] is for a lever or a plate. A lever may have been on from the start. */
    fun look(mark: Mark, isGone: Boolean, isOn: Boolean): List<Int> {
        val isDone = when (mark.task) {
            Task.SUPERBOOM, Task.WITHER, Task.KEY -> isGone
            Task.LEVER -> !isGone && levers.getOrPut(mark) { isOn } != isOn
            Task.PLATE -> isOn
            Task.PLACE, Task.MUSHROOM, Task.CHEST, Task.ITEM, Task.BAT -> false
        }
        return if (isDone) finish(mark) else emptyList()
    }

    /** What changes its block when it is done. */
    val blocks get() = left(Task.SUPERBOOM, Task.WITHER, Task.KEY, Task.LEVER, Task.PLATE)

    private fun left(vararg tasks: Task) = secrets.marks.filter { it.task in tasks && it !in done }

    private fun near(task: Task, at: BlockPos, far: Double) =
        left(task).minByOrNull { it.at.distSqr(at) }?.takeIf { it.at.closerThan(at, far) }

    private fun finish(mark: Mark?): List<Int> {
        if (mark == null || !done.add(mark)) return emptyList()
        blocked.clear()
        return mark.numbers.filter { secrets.steps(it).last() === mark }
    }

    private companion object {
        /** Blocks: a bat flies around, as in Skyblocker (LGPL-3.0); an item only rolls. */
        const val BAT = 16.0
        const val ITEM = 6.0
        const val BESIDE = 1.5
    }
}
