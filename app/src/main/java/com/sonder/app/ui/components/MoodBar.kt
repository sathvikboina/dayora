package com.sonder.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonder.app.R
import com.sonder.app.mood.Mood

/** Soft wash for the current theme, from the palette in the product brief. */
fun Mood.wash(dark: Boolean): Color = Color(if (dark) darkWash else lightWash)

/** Crisp foreground ink for the SVG line art on top of a wash. */
fun Mood.ink(dark: Boolean): Color = Color(if (dark) darkInk else lightInk)

val Mood.iconRes: Int
    get() = when (this) {
        Mood.BRIGHT -> R.drawable.ic_mood_bright
        Mood.WARM -> R.drawable.ic_mood_warm
        Mood.ORDINARY -> R.drawable.ic_mood_ordinary
        Mood.HEAVY -> R.drawable.ic_mood_heavy
        Mood.UNCLEAR -> R.drawable.ic_mood_unclear
    }

@Composable
fun MoodIcon(
    mood: Mood,
    modifier: Modifier = Modifier,
    size: Dp = 15.dp,
    tint: Color = LocalMoodInk(mood)
) {
    Icon(
        painter = painterResource(mood.iconRes),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size)
    )
}

@Composable
private fun LocalMoodInk(mood: Mood): Color {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return mood.ink(dark)
}

private fun Color.luminance(): Float =
    0.2126f * red + 0.7152f * green + 0.0722f * blue

/**
 * One compact row: four labelled moods plus an icon-only trailing pill for
 * "Hard to name". Selected pills keep the tap order, which the calendar uses
 * for its diagonal split.
 */
@Composable
fun MoodBar(
    selected: List<Mood>,
    onToggle: (Mood) -> Unit,
    modifier: Modifier = Modifier
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Mood.coreMoods.forEach { mood ->
            MoodPill(
                mood = mood,
                selected = mood in selected,
                dark = dark,
                iconOnly = false,
                onClick = { onToggle(mood) }
            )
        }
        MoodPill(
            mood = Mood.UNCLEAR,
            selected = Mood.UNCLEAR in selected,
            dark = dark,
            iconOnly = true,
            onClick = { onToggle(Mood.UNCLEAR) }
        )
    }
}

@Composable
private fun MoodPill(
    mood: Mood,
    selected: Boolean,
    dark: Boolean,
    iconOnly: Boolean,
    onClick: () -> Unit
) {
    val wash = mood.wash(dark)
    val ink = mood.ink(dark)
    val shape = RoundedCornerShape(percent = 50)
    val fill by animateColorAsState(
        targetValue = wash.copy(alpha = if (selected) 0.30f else 0.11f),
        animationSpec = tween(260),
        label = "mood_pill_fill"
    )
    val hairline by animateColorAsState(
        targetValue = wash.copy(alpha = if (selected) 0.88f else 0.28f),
        animationSpec = tween(260),
        label = "mood_pill_border"
    )
    Row(
        modifier = Modifier
            .height(28.dp)
            .clip(shape)
            .background(fill)
            .drawBehind {
                drawRoundRect(
                    color = hairline,
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size(size.width - 1f, size.height - 1f),
                    cornerRadius = CornerRadius(size.height / 2f),
                    style = Stroke(width = 1f)
                )
            }
            .selectable(
                selected = selected,
                role = Role.Checkbox,
                onClick = onClick
            )
            .semantics { contentDescription = mood.label }
            .padding(horizontal = if (iconOnly) 8.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        MoodIcon(
            mood = mood,
            size = if (iconOnly) 13.dp else 12.dp,
            tint = ink.copy(alpha = if (selected) 1f else 0.72f)
        )
        if (!iconOnly) {
            Text(
                text = mood.label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = ink.copy(alpha = if (selected) 1f else 0.72f),
                maxLines = 1
            )
        }
    }
}

/**
 * Calendar wash: ~20% translucent, with a 45° diagonal split between the two
 * chosen moods. Ordinary stays quieter so brighter/heavier days pop.
 */
fun moodTileBrush(moods: List<Mood>, dark: Boolean): Brush? {
    if (moods.isEmpty()) return null
    if (moods.size == 1) {
        val mood = moods.first()
        return Brush.verticalGradient(
            listOf(
                mood.wash(dark).copy(alpha = mood.washAlpha()),
                mood.wash(dark).copy(alpha = mood.washAlpha() * 0.72f)
            )
        )
    }
    val first = moods[0].wash(dark).copy(alpha = moods[0].washAlpha())
    val second = moods[1].wash(dark).copy(alpha = moods[1].washAlpha())
    return Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to first,
            0.45f to first,
            0.55f to second,
            1.00f to second
        )
    )
}

fun Mood.washAlpha(): Float = if (this == Mood.ORDINARY) 0.10f else 0.20f
