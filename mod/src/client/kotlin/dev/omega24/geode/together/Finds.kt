package dev.omega24.geode.together

import dev.omega24.geode.core.Signal

/** What you did just now that your party may know of, such as a secret. Who sees it says it here; the switch and the yes are not theirs. */
object Finds {
    val seen = Signal<Fact>()
}
