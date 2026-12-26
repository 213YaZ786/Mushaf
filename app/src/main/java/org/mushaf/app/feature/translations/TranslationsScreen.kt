package org.mushaf.app.feature.translations

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.mushaf.app.core.common.Languages
import org.mushaf.app.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.mushaf.app.data.quran.TranslationInfo
import org.mushaf.app.data.quran.Translations
import org.mushaf.app.data.settings.SettingsStore
import org.mushaf.app.navigation.LocalReadableInset
import org.mushaf.app.ui.component.FloatingAction
import org.mushaf.app.ui.component.FloatingFrame
import org.mushaf.app.ui.component.FloatingTop
import org.mushaf.app.ui.component.GlassSwitch
import org.mushaf.app.ui.component.LoadingMark
import org.mushaf.app.ui.component.PageGutter
import org.mushaf.app.ui.component.SearchPill
import org.mushaf.app.ui.component.ZoneSurface
import org.mushaf.app.ui.component.rememberHaptics
import org.mushaf.app.ui.icon.AppIcons

/**
 * The translations of the meanings: those shown, in order, then every one
 * the catalogues offer, by language. Picking one fetches it once.
 */
@Composable
fun TranslationsScreen(onBack: () -> Unit) {
    val translations: Translations = koinInject()
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val installed by translations.installed.collectAsState()
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    val busy = remember { mutableStateMapOf<String, Boolean>() }
    val failed = remember { mutableStateMapOf<String, Boolean>() }
    val catalog by produceState<List<TranslationInfo>?>(null) { value = translations.catalog() }

    fun choose(info: TranslationInfo, on: Boolean) {
        haptics.toggle(on)
        if (!on) {
            store.update { s -> s.copy(translations = s.translations - info.id) }
            return
        }
        if (installed.any { it.id == info.id }) {
            store.update { s -> s.copy(translations = (s.translations - info.id) + info.id) }
            return
        }
        busy[info.id] = true
        failed.remove(info.id)
        scope.launch {
            runCatching { translations.install(info) }
                .onSuccess { store.update { s -> s.copy(translations = (s.translations - info.id) + info.id) } }
                .onFailure { failed[info.id] = true; haptics.reject() }
            busy.remove(info.id)
        }
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    FloatingFrame(
        bottom = 0.dp,
        scroll = listState,
        top = {
            FloatingTop(stringResource(R.string.translations), leading = { FloatingAction(AppIcons.ArrowBack, stringResource(R.string.back), onBack) })
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                SearchPill(query, { query = it }, stringResource(R.string.language_or_translator), floating = true)
            }
        }
    ) { padding ->
        val inset = LocalReadableInset.current
        val shown = settings.translations.mapNotNull { id -> installed.firstOrNull { it.id == id } }
        val q = query.trim()
        val others = (installed.filter { it.id !in settings.translations } + catalog.orEmpty().filter { c -> installed.none { it.id == c.id } })
            .filter { q.isEmpty() || it.language.contains(q, true) || Languages.local(it.language).contains(q, true) || it.name.contains(q, true) }
            .sortedWith(compareBy({ Languages.local(it.language) }, { it.name }))
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, start = inset + PageGutter, end = inset + PageGutter, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (q.isEmpty()) {
                item { Heading(stringResource(R.string.shown)) }
                items(shown, key = { "s" + it.id }) { t -> TranslationRow(t, true, busy[t.id] == true, failed[t.id] == true) { on -> choose(t, on) } }
                item { Heading(if (catalog == null) stringResource(R.string.looking_translations) else pluralStringResource(R.plurals.more_translations, others.size, others.size)) }
            }
            items(others, key = { it.id }) { t ->
                TranslationRow(t, false, busy[t.id] == true, failed[t.id] == true) { on -> choose(t, on) }
            }
            item { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun TranslationRow(t: TranslationInfo, on: Boolean, busy: Boolean, failed: Boolean, onChange: (Boolean) -> Unit) {
    val haptics = rememberHaptics()
    // The row is the control and its switch only its picture: one thing to focus, told on or off.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/selection/Toggleable.kt#toggleable
    val toggle = Modifier.toggleable(value = on, enabled = !busy, role = Role.Switch) { haptics.toggle(it); onChange(it) }
    ZoneSurface(shape = RoundedCornerShape(22.dp), accent = on, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).then(toggle)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (failed) stringResource(R.string.translation_failed, Languages.local(t.language)) else Languages.local(t.language),
                    style = MaterialTheme.typography.bodyMedium,
                    // On the accent wash, the zone's own ink.
                    color = if (failed) MaterialTheme.colorScheme.error else if (on) LocalContentColor.current else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // The mark of a download stands in the switch's own room.
            Box(contentAlignment = Alignment.Center) {
                GlassSwitch(checked = on, onCheckedChange = null, modifier = Modifier.alpha(if (busy) 0f else 1f))
                if (busy) LoadingMark(size = 28.dp)
            }
        }
    }
}

