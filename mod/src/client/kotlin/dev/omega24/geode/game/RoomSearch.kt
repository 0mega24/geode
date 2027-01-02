package dev.omega24.geode.game

import dev.omega24.geode.core.log
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/**
 * Looks in [file] beside the game, one look at a time, and tells of it in the game. Without the file there is no more
 * look. The blocks of a look may change while it reads them: then only that one fails, and only the first is logged.
 */
class RoomSearch<T>(private val file: CompletableFuture<T>, private val beside: Executor, private val game: Executor) {
    private var isLooking = false
    private var hasFailed = false

    fun <R : Any> look(find: (T) -> R?, found: (R) -> Unit) {
        val isLost = file.isCompletedExceptionally && hasFailed
        if (isLooking || isLost) return
        isLooking = true
        file.thenApplyAsync(find, beside).whenCompleteAsync({ room: R?, error: Throwable? ->
            isLooking = false
            if (error != null && !hasFailed) log.error("The room of the dungeon was not found", error)
            hasFailed = hasFailed || error != null
            if (room != null) found(room)
        }, game)
    }
}
