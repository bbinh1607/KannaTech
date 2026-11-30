package loli.kanna.jobtracker.presentation.habit.home.components

import loli.kanna.localization.weekdayLabel
import loli.kanna.ui.motion.LocalMotionEnabled
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.*
import kotlin.time.Clock
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.Res
import loli.kanna.resources.habit_today

@Composable
fun HabitCalendarStrip(
    selectedDate: LocalDate,
    onDateSelected: (LocalDate) -> Unit,
) {
    val today = Clock.System
        .now()
        .toLocalDateTime(TimeZone.currentSystemDefault())
        .date

    val dates = remember(today) { (-30..30).map { today.plus(it, DateTimeUnit.DAY) } }
    val initialDateIndex = dates.indexOf(selectedDate).takeIf { it >= 0 } ?: 30
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (initialDateIndex - 2).coerceAtLeast(0))

    val motion = LocalMotionEnabled.current
    LaunchedEffect(selectedDate, dates, motion) {
        val index = dates.indexOf(selectedDate)
        if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            val target = (index - 2).coerceAtLeast(0)
            if (motion) listState.animateScrollToItem(target) else listState.scrollToItem(target)
        }
    }

    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items(dates, key = { it.toString() }) { date ->
            val isSelected = date == selectedDate
            val isToday = date == today
            val todayLabel = if (isToday) stringResource(Res.string.habit_today) else null
            val corner by animateDpAsState(
                if (isSelected) 24.dp else 16.dp,
                if (motion) tween(200) else snap(), label = "calendarCorner",
            )
            val shape = RoundedCornerShape(corner)
            val colors = MaterialTheme.colorScheme
            val background by animateColorAsState(
                if (isSelected) colors.primary else colors.surfaceContainerLow,
                if (motion) tween(190) else snap(), label = "calendarSelectionColor",
            )
            val scale by animateFloatAsState(
                if (motion && !isSelected) 0.95f else 1f,
                if (motion) tween(200) else snap(), label = "calendarSelectionScale",
            )
            val todayOutline = if (isToday && !isSelected) {
                Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape)
            } else Modifier
            Column(
                modifier = Modifier
                    .width(48.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(shape)
                    .background(background)
                    .then(todayOutline)
                    .selectable(selected = isSelected, onClick = { onDateSelected(date) })
                    .semantics { contentDescription = listOfNotNull(todayLabel, date.toString()).joinToString(", ") }
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val dayText = weekdayLabel(date.dayOfWeek.ordinal + 1)
                Text(
                    dayText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    date.dayOfMonth.toString(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
