package dev.omega24.geode.core

import dev.omega24.geode.engine.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The date, for what is saved and for how long ago something was. With `Util.getMillis`, which is for what moves and
 * stands in no file, it is the only way to ask for the time: a test that runs faster than the PC moves both.
 */
object Dates {
    fun now() = Clock.date.asLong

    fun local(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now()), ZoneId.systemDefault())
}
