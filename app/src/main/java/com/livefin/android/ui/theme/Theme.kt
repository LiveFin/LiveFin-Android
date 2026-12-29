package com.livefin.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.livefin.android.data.model.BaseItemDto
import java.time.LocalDate
import java.time.LocalTime

val LiveFinBackground = Color(0xFF080B12)
val LiveFinSurface = Color(0xFF111726)
val LiveFinSurfaceElevated = Color(0xFF192238)
val LiveFinCyan = Color(0xFF00E5FF)
val LiveFinBlue = Color(0xFF007AFF)
val LiveFinRed = Color(0xFFF24040)
val JellyfinPurple = Color(0xFFAA5CC3)
val JellyfinCyan = Color(0xFF00A4DC)

enum class HomeCategory(
    val label: String,
    val primaryColor: Color,
    val secondaryColor: Color = primaryColor
) {
    ALL("All", Color(0xFF408CFF), Color(0xFF007AFF)),
    DVR("DVR", Color(0xFFF24040), Color(0xFFC42034)),
    SHOWS("Shows", Color(0xFFA659F2), Color(0xFF6B38D4)),
    MOVIES("Movies", Color(0xFFEB4059), Color(0xFFB32445)),
    SPORTS("Sports", Color(0xFF2ECC70), Color(0xFF178A4A)),
    KIDS("Kids", Color(0xFFFF9926), Color(0xFFF26166)),
    NEWS("News", Color(0xFF3899FF), Color(0xFF1C60CC));

    fun ambientGradient(): Brush = Brush.verticalGradient(
        colors = listOf(
            primaryColor.copy(alpha = 0.32f),
            secondaryColor.copy(alpha = 0.12f),
            LiveFinBackground
        )
    )
}

fun epgBlockColor(program: BaseItemDto): Color {
    val genres = program.genres.orEmpty().map { it.lowercase() }
    return when {
        program.isMovie == true || genres.any { it.contains("movie") } -> Color(0xFF7B42BC)
        program.isSports == true || genres.any { it.contains("sport") } -> Color(0xFF1F8A4C)
        program.isNews == true || genres.any { it.contains("news") } -> Color(0xFFC46B1E)
        program.isKids == true || genres.any { it.contains("kid") || it.contains("anim") } -> Color(0xFFBF3B7A)
        genres.any { it.contains("doc") } -> Color(0xFF1E7E8C)
        else -> Color(0xFF2457A6)
    }
}

fun customGreeting(username: String): String {
    val display = username.ifBlank { "there" }
    val today = LocalDate.now()
    if (today.monthValue == 12 && today.dayOfMonth in 24..26) return "Happy Holidays, $display"
    if (today.monthValue == 1 && today.dayOfMonth == 1) return "Happy New Year, $display"
    if (today.monthValue == 10 && today.dayOfMonth == 31) return "Happy Halloween, $display"
    return when (LocalTime.now().hour) {
        in 5..11 -> "Good Morning, $display"
        in 12..16 -> "Good Afternoon, $display"
        in 17..21 -> "Good Evening, $display"
        else -> "Late Night, $display"
    }
}

private val LiveFinDarkScheme = darkColorScheme(
    primary = LiveFinCyan,
    onPrimary = Color.Black,
    secondary = LiveFinBlue,
    onSecondary = Color.White,
    tertiary = JellyfinPurple,
    background = LiveFinBackground,
    onBackground = Color.White,
    surface = LiveFinSurface,
    onSurface = Color.White,
    surfaceVariant = LiveFinSurfaceElevated,
    onSurfaceVariant = Color(0xFFB4C0D8),
    error = LiveFinRed,
    onError = Color.White
)

@Composable
fun LiveFinTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LiveFinDarkScheme,
        content = content
    )
}
