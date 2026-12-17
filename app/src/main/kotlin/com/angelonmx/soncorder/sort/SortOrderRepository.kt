package com.angelonmx.soncorder.sort

import android.content.Context
import com.angelonmx.soncorder.domain.recordings_list.Recording
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Como se ordenan las grabaciones dentro de una carpeta. */
enum class RecordingSortOrder {
    NAME,
    NEWEST,
    OLDEST,
    ;

    fun sort(recordings: List<Recording>): List<Recording> = when (this) {
        NAME -> recordings.sortedBy { it.name.lowercase() }
        NEWEST -> recordings.sortedByDescending { it.dateTaken }
        OLDEST -> recordings.sortedBy { it.dateTaken }
    }

    companion object {
        val DEFAULT = NEWEST
        fun fromName(name: String?): RecordingSortOrder =
            entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

@Singleton
class SortOrderRepository @Inject constructor(
    @param:ApplicationContext context: Context,
) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _order = MutableStateFlow(
        RecordingSortOrder.fromName(prefs.getString(KEY_ORDER, null))
    )
    val order: StateFlow<RecordingSortOrder> = _order.asStateFlow()

    fun set(order: RecordingSortOrder) {
        _order.value = order
        prefs.edit().putString(KEY_ORDER, order.name).apply()
    }

    private companion object {
        const val PREFS_NAME = "soncorder_sort"
        const val KEY_ORDER = "recording_sort_order"
    }
}
