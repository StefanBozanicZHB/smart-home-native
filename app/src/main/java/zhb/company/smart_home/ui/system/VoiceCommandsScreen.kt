package zhb.company.smart_home.ui.system

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Fence
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import zhb.company.smart_home.R
import zhb.company.smart_home.data.wall.RadioStations
import zhb.company.smart_home.domain.wall.VoiceExample
import zhb.company.smart_home.domain.wall.VoiceGuide
import zhb.company.smart_home.domain.wall.VoiceGuideSection
import zhb.company.smart_home.ui.components.CardHeader
import zhb.company.smart_home.ui.components.DashboardCard
import zhb.company.smart_home.ui.components.ScreenHeader
import zhb.company.smart_home.ui.components.animatedItem

/**
 * Every voice command the app understands, with sentences to say ([VoiceGuide], each checked
 * against the parser by a test) and where it runs: gates straight from the phone, the rest on
 * the wall tablet.
 */
@Composable
fun VoiceCommandsScreen(onBack: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        animatedItem("voice-header") {
            ScreenHeader(title = stringResource(R.string.voice_title), horizontalPadding = 0.dp, onBack = onBack)
        }
        animatedItem("voice-intro") {
            DashboardCard {
                CardHeader(Icons.Outlined.Mic, stringResource(R.string.voice_how_title))
                Note(stringResource(R.string.voice_how))
            }
        }
        VoiceGuide.sections.forEach { (section, examples) ->
            animatedItem("voice-${section.name}") { SectionCard(section, examples) }
        }
    }
}

@Composable
private fun SectionCard(section: VoiceGuideSection, examples: List<VoiceExample>) {
    val (icon, title, where) = when (section) {
        VoiceGuideSection.GATES -> Triple(Icons.Outlined.Fence, R.string.voice_gates, R.string.voice_gates_where)
        VoiceGuideSection.AC -> Triple(Icons.Outlined.AcUnit, R.string.voice_ac, R.string.voice_ac_where)
        VoiceGuideSection.LIGHT -> Triple(Icons.Outlined.Lightbulb, R.string.voice_light, R.string.voice_light_where)
        VoiceGuideSection.RADIO -> Triple(Icons.Outlined.Radio, R.string.voice_radio, R.string.voice_tablet)
        VoiceGuideSection.VOLUME -> Triple(Icons.AutoMirrored.Outlined.VolumeUp, R.string.voice_volume, R.string.voice_volume_where)
        VoiceGuideSection.NEWS -> Triple(Icons.Outlined.Newspaper, R.string.voice_news, R.string.voice_news_where)
    }
    DashboardCard {
        CardHeader(icon, stringResource(title))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            examples.forEach { Text("„${it.phrase}“", style = MaterialTheme.typography.bodyLarge) }
        }
        Note(stringResource(where))
        when (section) {
            VoiceGuideSection.RADIO -> Note(stringResource(R.string.voice_radio_stations, RadioStations.ALL.joinToString(", ") { it.name }))
            VoiceGuideSection.LIGHT -> Note(stringResource(R.string.voice_light_colors))
            VoiceGuideSection.AC -> Note(stringResource(R.string.voice_ac_words))
            VoiceGuideSection.GATES -> Note(stringResource(R.string.voice_gates_words))
            else -> Unit
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@androidx.compose.ui.tooling.preview.Preview(name = "Voice commands", heightDp = 1800)
@Composable
private fun VoiceCommandsPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        Surface { VoiceCommandsScreen(onBack = {}) }
    }
}
