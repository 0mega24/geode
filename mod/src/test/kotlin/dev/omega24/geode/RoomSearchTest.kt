package dev.omega24.geode

import dev.omega24.geode.game.RoomSearch
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import kotlin.test.assertEquals

class RoomSearchTest {
    private val asked = ArrayList<String>()
    private val found = ArrayList<String>()

    private fun searchIn(file: CompletableFuture<String>) = RoomSearch(file, Runnable::run, Runnable::run)

    private fun RoomSearch<String>.ask(room: () -> String?) = look({
        asked += it
        room()
    }) { found += it }

    @Test
    fun `a chunk that changes during a look does not end the search`() {
        val search = searchIn(CompletableFuture.completedFuture("plans"))
        search.ask { error("the chunk changed") }
        search.ask { null }
        search.ask { "atlas-6" }
        assertEquals(listOf("plans", "plans", "plans"), asked)
        assertEquals(listOf("atlas-6"), found)
    }

    @Test
    fun `without the file it asks no more`() {
        val search = searchIn(CompletableFuture.failedFuture(IllegalStateException("no file")))
        repeat(3) { search.ask { "atlas-6" } }
        assertEquals(emptyList(), asked + found)
    }

    @Test
    fun `while one look runs there is no second`() {
        val file = CompletableFuture<String>()
        val search = searchIn(file)
        repeat(3) { search.ask { "atlas-6" } }
        file.complete("plans")
        assertEquals(listOf("plans"), asked)
    }
}
