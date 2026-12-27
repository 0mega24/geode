package dev.omega24.geode.core

import jdk.jfr.Event
import jdk.jfr.Name
import jdk.jfr.StackTrace

/** One frame in a flight recording: all of it, and the part of Geode, in nanoseconds. */
@Name("geode.Frame")
@StackTrace(false)
class FrameEvent(
    @JvmField val whole: Long,
    @JvmField val geode: Long,
) : Event() {
    companion object {
        fun send(whole: Long, geode: Long) = FrameEvent(whole, geode).commit()
    }
}
