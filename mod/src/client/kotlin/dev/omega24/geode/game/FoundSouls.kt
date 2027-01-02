package dev.omega24.geode.game

/** What the module that keeps your souls knows, for the chat. */
object FoundSouls {
    /** After the line about a found soul: how many you have on this island, as `13/80`; null when that is not known. */
    var count: (Message) -> String? = { null }
}
