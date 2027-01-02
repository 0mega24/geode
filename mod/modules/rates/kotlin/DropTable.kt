package dev.omega24.geode.module.rates

/** All that you got in this session, one row for each item, in the order and with the words that you chose. */
class DropTable {
    enum class Column(val title: String) {
        NAME("Item"),
        TOTAL("Amount"),
        HOUR("Per hour"),
        COINS("NPC value"),
    }

    class Row(val name: String, val total: Double, val hour: Double?, val coins: Double)

    var column = Column.TOTAL
        private set

    /** The largest first, or the name that is last. */
    var isDown = true
        private set
    var words = ""

    /** The same column again turns it round. */
    fun sort(by: Column) {
        isDown = if (by == column) !isDown else by != Column.NAME
        column = by
    }

    fun read(all: List<Row>): List<Row> {
        val typed = words.lowercase().split(' ').filter(String::isNotEmpty)
        val found = all.filter { row ->
            row.name.withoutColors
                .lowercase()
                .let { name -> typed.all { it in name } }
        }
        val byName = compareBy<Row> { it.name.withoutColors }
        val order = when (column) {
            Column.NAME -> byName
            Column.TOTAL -> compareBy { it.total }
            Column.HOUR -> compareBy { it.hour ?: 0.0 }
            Column.COINS -> compareBy { it.coins }
        }
        return found.sortedWith((if (isDown) order.reversed() else order).then(byName))
    }
}
