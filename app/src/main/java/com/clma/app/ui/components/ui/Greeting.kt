package com.clma.app.ui.components.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import com.clma.app.R
import java.util.Calendar

/** Greeting text chosen from the current hour of the day (device time zone). */
@Composable
fun Greeting(
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineMedium
) {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    Text(
        text = stringResource(greetingResForHour(hour)),
        style = style,
        modifier = modifier,
    )
}

/**
 * 05:00-11:59 morning, 12:00-17:59 afternoon, 18:00-22:59 evening, 23:00-04:59 night.
 * Hours outside 0..23 fall back to the night greeting.
 */
internal fun greetingResForHour(hour: Int): Int = when (hour) {
    in 5..11 -> R.string.menu_page_morning_greeting
    in 12..17 -> R.string.menu_page_afternoon_greeting
    in 18..22 -> R.string.menu_page_evening_greeting
    else -> R.string.menu_page_night_greeting
}
