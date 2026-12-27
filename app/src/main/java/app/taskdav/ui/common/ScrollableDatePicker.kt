package app.taskdav.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.taskdav.R
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val BASE_YEAR = 2000
private const val PAGE_COUNT = 1200 // 100 years, one page per month

private fun utcCalendar(): Calendar =
    Calendar.getInstance(TimeZone.getTimeZone("UTC"))

private fun utcDate(year: Int, month: Int, day: Int): Long =
    utcCalendar().apply {
        clear()
        set(year, month, day)
    }.timeInMillis

private fun pageOf(utcMillis: Long): Int {
    val cal = utcCalendar().apply { timeInMillis = utcMillis }
    return ((cal.get(Calendar.YEAR) - BASE_YEAR) * 12 + cal.get(Calendar.MONTH))
        .coerceIn(0, PAGE_COUNT - 1)
}

/**
 * Date picker starting weeks on Sunday, with a vertically snapping month pager
 * (scroll up/down to move through months, or use the arrows).
 */
@Composable
fun ScrollableDatePickerDialog(
    initialUtcMillis: Long,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val locale = LocalConfiguration.current.locales.let { locales ->
        if (locales.isEmpty) Locale.getDefault() else locales[0]
    }
    val todayUtc = remember {
        val now = Calendar.getInstance()
        utcDate(now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH))
    }
    var selectedUtc by remember { mutableStateOf(initialUtcMillis) }
    val pagerState = rememberPagerState(initialPage = pageOf(initialUtcMillis)) { PAGE_COUNT }
    val scope = rememberCoroutineScope()
    val monthFormatter = remember(locale) {
        SimpleDateFormat("MMMM yyyy", locale).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }
    val dateFormatter = remember(locale) {
        SimpleDateFormat("EEEE, d 'de' MMMM 'de' yyyy", locale).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }
    val weekdays = remember(locale) {
        val cal = utcCalendar().apply { clear(); set(2024, Calendar.JANUARY, 7) } // a Sunday
        List(7) {
            val day = cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, locale)
                ?.trim()?.trimEnd('.')?.take(3)?.uppercase(locale)
                ?: ""
            cal.add(Calendar.DAY_OF_MONTH, 1)
            day
        }
    }
    val pageCal = remember(pagerState.currentPage) {
        utcCalendar().apply {
            clear()
            set(BASE_YEAR, Calendar.JANUARY, 1)
            add(Calendar.MONTH, pagerState.currentPage)
        }
    }
    val pageYear = pageCal.get(Calendar.YEAR)
    val pageMonth = pageCal.get(Calendar.MONTH)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    stringResource(R.string.datetime_select_date),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    dateFormatter.format(Date(selectedUtc)),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            scope.launch { pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0)) }
                        },
                        enabled = pagerState.currentPage > 0,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.calendar_cd_prev_month),
                        )
                    }
                    Text(
                        monthFormatter.format(Date(pageCal.timeInMillis)).replaceFirstChar { it.titlecase(locale) },
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(PAGE_COUNT - 1))
                            }
                        },
                        enabled = pagerState.currentPage < PAGE_COUNT - 1,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.calendar_cd_next_month),
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    weekdays.forEach { label ->
                        Text(
                            label,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth().height((6 * 44).dp),
                ) { page ->
                    val cal = utcCalendar().apply {
                        clear()
                        set(BASE_YEAR, Calendar.JANUARY, 1)
                        add(Calendar.MONTH, page)
                    }
                    val year = cal.get(Calendar.YEAR)
                    val month = cal.get(Calendar.MONTH)
                    val first = utcCalendar().apply { clear(); set(year, month, 1) }
                    val offset = (first.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY + 7) % 7
                    first.add(Calendar.DAY_OF_MONTH, -offset)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        repeat(6) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(44.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                repeat(7) {
                                    val dayCal = utcCalendar().apply {
                                        timeInMillis = first.timeInMillis
                                        add(Calendar.DAY_OF_MONTH, it)
                                    }
                                    val dayMillis = utcDate(
                                        dayCal.get(Calendar.YEAR),
                                        dayCal.get(Calendar.MONTH),
                                        dayCal.get(Calendar.DAY_OF_MONTH),
                                    )
                                    val inMonth = dayCal.get(Calendar.MONTH) == month
                                    val selected = dayMillis == selectedUtc
                                    val isToday = dayMillis == todayUtc
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .then(
                                                    when {
                                                        selected -> Modifier.background(MaterialTheme.colorScheme.primary)
                                                        isToday -> Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                                                        else -> Modifier
                                                    },
                                                )
                                                .clickable { selectedUtc = dayMillis },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                dayCal.get(Calendar.DAY_OF_MONTH).toString(),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = when {
                                                    selected -> MaterialTheme.colorScheme.onPrimary
                                                    isToday -> MaterialTheme.colorScheme.onPrimaryContainer
                                                    !inMonth -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                                                    else -> MaterialTheme.colorScheme.onSurface
                                                },
                                            )
                                        }
                                    }
                                    first.add(Calendar.DAY_OF_MONTH, 1)
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    TextButton(onClick = { onConfirm(selectedUtc) }) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}
