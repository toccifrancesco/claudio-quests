package dev.claudio.quests.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.claudio.quests.data.Quest
import dev.claudio.quests.domain.DateStyle
import dev.claudio.quests.domain.weekdayShort
import dev.claudio.design.TeColors
import dev.claudio.design.TeLabel
import dev.claudio.design.TeType
import dev.claudio.design.quietClickable

@Composable
fun SearchResults(
    query: String,
    results: List<Quest>,
    dateStyle: DateStyle,
    onOpen: (Quest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalQuestPalette.current
    Column(modifier) {
        TeLabel(
            if (results.isEmpty()) "no quests match \"$query\"" else "${results.size} found",
            modifier = Modifier.padding(vertical = 10.dp),
        )
        LazyColumn {
            items(results, key = { it.id }) { quest ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .quietClickable { onOpen(quest) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(4.dp).height(36.dp).background(palette.of(quest.type).copy(alpha = if (quest.done) 0.35f else 1f)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        TeLabel("${quest.date.weekdayShort()} ${dateStyle.format(quest.date)}" + if (quest.done) " · done" else "")
                        Text(
                            quest.title.ifBlank { quest.body.lineSequence().firstOrNull().orEmpty() },
                            style = TeType.title,
                            color = if (quest.done) TeColors.Dim else TeColors.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
