package com.sonder.app.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.sonder.app.MainActivity
import com.sonder.app.data.local.SonderDatabase
import com.sonder.app.data.local.entity.EmergentDayWeather
import com.sonder.app.util.DateDisplayFormatter
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/**
 * Glance home-screen widget. It shows only today's emergent weather and the
 * number of Moments kept — never entry text. Tapping opens Sonder.
 */
class SonderGlanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val unmigrated = context.getDatabasePath("sonder.db").exists()
        val moments = if (unmigrated) {
            null
        } else {
            runCatching {
                val dao = SonderDatabase.getInstance(context).momentDao()
                val today = DateDisplayFormatter.toStorageIso(LocalDate.now())
                dao.observeMomentsForDate(today).first()
            }.getOrNull()
        }
        val weather = moments?.let { EmergentDayWeather.derive(it) }
        val count = moments?.size ?: 0

        val bgColor = ColorProvider(day = Color(0xFFF7F1E8), night = Color(0xFF1A1E26))
        val brandColor = ColorProvider(day = Color(0xFF8A7A66), night = Color(0xFFB39F88))
        val titleColor = ColorProvider(day = Color(0xFF2C2925), night = Color(0xFFF3ECE2))
        val subColor = ColorProvider(day = Color(0xFF6B645C), night = Color(0xFFACA399))
        val hintColor = ColorProvider(day = Color(0xFF9A9084), night = Color(0xFF888078))

        provideContent {
            GlanceTheme {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(bgColor)
                        .cornerRadius(22.dp)
                        .padding(16.dp)
                        .clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java)))
                ) {
                    Text(
                        text = "SONDER",
                        style = TextStyle(
                            color = brandColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Spacer(modifier = GlanceModifier.height(8.dp))
                    Text(
                        text = if (moments == null) "Vault locked" else (weather?.label ?: "Quiet day"),
                        style = TextStyle(
                            color = titleColor,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = when {
                            moments == null -> "Open Sonder to unlock"
                            count == 0 -> "No moments yet today"
                            count == 1 -> "1 moment today"
                            else -> "$count moments today"
                        },
                        style = TextStyle(
                            color = subColor,
                            fontSize = 13.sp
                        )
                    )
                    Spacer(modifier = GlanceModifier.height(10.dp))
                    Text(
                        text = "Tap to open Sonder",
                        style = TextStyle(
                            color = hintColor,
                            fontSize = 11.sp
                        )
                    )
                }
            }
        }
    }

    companion object {
        suspend fun refresh(context: Context) {
            runCatching { SonderGlanceWidget().updateAll(context) }
        }
    }
}

class SonderGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SonderGlanceWidget()
}
