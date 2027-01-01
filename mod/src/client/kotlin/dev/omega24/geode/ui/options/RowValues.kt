package dev.omega24.geode.ui.options

import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Setting

/** What the rows of an order or a list say. */
internal class RowValues {
    /** The list that you want to have back as it came; what you wrote goes, so it asks once more. */
    var asks: Setting<*>? = null

    fun of(setting: Setting<*>) = (setting.kind as? ListSetting)?.split(setting.shown) ?: setting.shown.split(',')

    fun set(setting: Setting<*>, rows: List<String>) {
        asks = null
        setting.set((setting.kind as? ListSetting)?.join(rows) ?: rows.joinToString(","))
    }

    /** Writes the row [at] anew; behind the last one it is a new row. */
    fun change(setting: Setting<*>, at: Int, row: String) {
        val old = of(setting)
        set(setting, if (at < old.size) old.mapIndexed { i, one -> if (i == at) row else one } else old + row)
    }
}
