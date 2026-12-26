package org.mushaf.app.feature.mushaf

import org.mushaf.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.mushaf.app.feature.common.EvenRows
import org.mushaf.app.ui.component.FloatingAction
import org.mushaf.app.ui.component.FloatingPane
import org.mushaf.app.ui.component.PageGutter
import org.mushaf.app.ui.icon.AppIcons

/**
 * A rule of the colour-coded mushaf, with the colour each palette of the
 * tajweed fonts draws it in (light, and the dark one used on dark pages).
 * Rules and names as Quran.com's legend for the same fonts
 * (quran.com-frontend-next, TajweedBar), colours read from the fonts' CPAL.
 */
private class Rule(val name: Int, val light: Long, val dark: Long)

private val RULES = listOf(
    Rule(R.string.tj_silent, 0xFFA5A5A5, 0xFF9D9999),
    Rule(R.string.tj_madd2, 0xFFCE9E00, 0xFFFFC1E0),
    Rule(R.string.tj_madd246, 0xFFFF7B00, 0xFFFF8E3B),
    Rule(R.string.tj_madd45, 0xFFF40000, 0xFFFF5E8E),
    Rule(R.string.tj_madd6, 0xFFB50000, 0xFFE30000),
    Rule(R.string.tj_ghunna, 0xFF09B000, 0xFF26B55D),
    Rule(R.string.tj_qalqala, 0xFF2FADFF, 0xFF00DEFF),
    Rule(R.string.tj_tafkhim, 0xFF3F48E6, 0xFF3C84D5)
)

/** The colours of the tajweed pages and what each one asks of the reciter. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TajweedLegend(dark: Boolean, onClose: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = PageGutter, vertical = 12.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        FloatingPane(shape = RoundedCornerShape(28.dp), modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.tajweed_colours), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    FloatingAction(AppIcons.Close, stringResource(R.string.close), onClose)
                }
                Spacer(Modifier.size(12.dp))
                // The rules in as many columns as the width holds.
                EvenRows(minSlot = 150.dp, gap = 10.dp) {
                    for (r in RULES) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(14.dp).background(Color(if (dark) r.dark else r.light), CircleShape))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(r.name), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}
