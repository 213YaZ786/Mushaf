package org.mushaf.app.feature.mushaf

import androidx.compose.runtime.mutableStateSetOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.core.quran.PAGES
import org.mushaf.app.core.reading.Days
import org.mushaf.app.data.settings.SettingsStore

/**
 * Where the reader is: the page shown, kept so the app opens there again,
 * and the place another screen asks the mushaf to go to (the index, a
 * search result, a bookmark), with the ayah to point at once there.
 */
class Reader(private val settings: SettingsStore, private val quran: org.mushaf.app.data.quran.Quran) {

    private val _page = MutableStateFlow(settings.current.page.coerceIn(1, PAGES))
    val page: StateFlow<Int> = _page.asStateFlow()

    /** A page asked for by another screen, taken once by the mushaf. */
    private val _goTo = MutableStateFlow<Int?>(null)
    val goTo: StateFlow<Int?> = _goTo.asStateFlow()

    /** The ayah to point at after a jump, until the reader moves on. */
    private val _marked = MutableStateFlow<AyahKey?>(null)
    val marked: StateFlow<AyahKey?> = _marked.asStateFlow()

    /** Pages whose surah opening has played since the app started: it plays once. */
    val opened = mutableStateSetOf<Int>()

    /**
     * The mushaf shows [page], [step] pages at a time: remembered. Not while another page is asked for: the one left on
     * screen would be written over the place just restored or gone to; false then, and nothing counts as read.
     */
    fun shown(page: Int, step: Int = 1): Boolean {
        val p = page.coerceIn(1, PAGES)
        val asked = _goTo.value
        if (asked != null && asked !in p until p + step) return false
        if (_page.value == p) return true
        // A page turned (one or two on, or back), not a jump, counts as read today.
        val turned = kotlin.math.abs(p - _page.value) <= 2
        _page.value = p
        val today = Days.now().toEpochDay()
        settings.update {
            it.copy(
                page = p,
                // A page turned: today is a day read.
                readDays = if (today in it.readDays) it.readDays else (it.readDays + today).takeLast(400),
                pagesByDay = if (!turned) it.pagesByDay else (it.pagesByDay + (today to (it.pagesByDay[today] ?: 0) + 1))
                    .entries.sortedBy { e -> e.key }.takeLast(400).associate { e -> e.key to e.value }
            )
        }
        return true
    }

    /** Asks the mushaf for [page]; [restored] from a backup, it is the reader's place at once, and no page counts as read. */
    fun go(page: Int, mark: AyahKey? = null, restored: Boolean = false) {
        if (restored) _page.value = page.coerceIn(1, PAGES)
        _marked.value = mark
        _goTo.value = page.coerceIn(1, PAGES)
    }

    fun wentTo() {
        _goTo.value = null
    }

    fun unmark() {
        _marked.value = null
    }
}
