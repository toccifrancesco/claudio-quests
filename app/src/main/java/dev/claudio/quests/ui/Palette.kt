package dev.claudio.quests.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.claudio.quests.data.QuestsSettings
import dev.claudio.quests.data.QuestType
import dev.claudio.design.TeColors

@Immutable
data class QuestPalette(val main: Color, val side: Color, val fact: Color) {
    fun of(type: QuestType): Color = when (type) {
        QuestType.MAIN -> main
        QuestType.SIDE -> side
        QuestType.FACT -> fact
    }

    companion object {
        fun from(s: QuestsSettings) = QuestPalette(Color(s.mainColor), Color(s.sideColor), Color(s.factColor))
    }
}

val LocalQuestPalette = staticCompositionLocalOf {
    QuestPalette.from(QuestsSettings())
}

/** White text on dark fills, black on light ones (e.g. a yellow the user picked). */
fun contentOn(background: Color): Color = if (background.luminance() > 0.55f) TeColors.Black else TeColors.White

/** Colors offered in settings, besides free hex input. */
val PresetColors: List<Long> = listOf(
    0xFF2E6BFF, // blue
    0xFF00B4FF, // cyan
    0xFF00D26A, // green
    0xFFFFD400, // yellow
    0xFFFF4F00, // orange
    0xFFFF2E2E, // red
    0xFFFF2BD6, // magenta
    0xFF8A5CFF, // violet
)
