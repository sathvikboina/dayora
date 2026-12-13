package com.sonder.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sonder.app.mood.Mood
import com.sonder.app.ui.theme.SonderTheme
import com.sonder.app.util.DateDisplayFormatter
import java.time.LocalDate
import java.time.Year

/**
 * Compact Year-in-Pixels mood heatmap showing each day of [year] colored by its logged [Mood].
 */
@Composable
fun YearInPixelsGrid(
    year: Int,
    dayMoods: Map<String, List<Mood>>,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val start = LocalDate.of(year, 1, 1)
    val totalDays = if (Year.isLeap(year.toLong())) 366 else 365
    val columns = (totalDays + 6) / 7

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "$year in Pixels",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            for (week in 0 until columns) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (dayOfWeek in 0 until 7) {
                        val offset = week * 7 + dayOfWeek
                        if (offset < totalDays) {
                            val date = start.plusDays(offset.toLong())
                            val iso = DateDisplayFormatter.toStorageIso(date)
                            val primaryMood = dayMoods[iso]?.firstOrNull()
                            val cellColor = if (primaryMood != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(cellColor)
                                    .clickable { onDayClick(date) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun YearInPixelsGridPreview() {
    SonderTheme {
        YearInPixelsGrid(
            year = 2026,
            dayMoods = mapOf("2026-12-13" to listOf(Mood.WARM)),
            onDayClick = {},
            modifier = Modifier.padding(16.dp)
        )
    }
}
