package dev.omega24.geode.together

/** A server can say what it likes, as often as it likes. In the log each of it is one short line, and only so many a minute. */
class QuietLog(private val now: () -> Long, private val write: (String) -> Unit) : (String) -> Unit {
    private var since = now()
    private var count = 0

    @Synchronized
    override fun invoke(text: String) {
        if (now() - since !in 0..<MINUTE) {
            since = now()
            count = 0
        }
        count += 1
        if (count < MOST) write(text.take(LONGEST).replace(BREAKS, " "))
        if (count == MOST) write("and more, which is left out for a minute")
    }

    private companion object {
        const val MINUTE = 60_000L
        const val MOST = 20
        const val LONGEST = 200
        val BREAKS = Regex("""[\p{Cntrl}\u2028\u2029]+""")
    }
}
