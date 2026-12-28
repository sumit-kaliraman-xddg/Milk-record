package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CalendarDate
import com.example.data.MonthSummary
import com.example.data.formatInr
import com.example.data.formatQuantity
import com.example.ui.components.HeroStatCard
import com.example.ui.components.MilkRecordDayRow
import com.example.ui.components.MonthNavigatorBar
import com.example.ui.theme.LocalMilkColors
import com.example.ui.theme.TabularNumberMedium
import com.example.ui.theme.TabularNumberSmall
import kotlin.math.roundToInt

@Composable
fun SummaryScreen(
    summary: MonthSummary,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onShareSummary: () -> Unit,
    onOpenDay: (CalendarDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val milkColors = LocalMilkColors.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "month_navigator") {
                MonthNavigatorBar(
                    monthDate = summary.monthDate,
                    onPrevMonth = onPrevMonth,
                    onNextMonth = onNextMonth,
                    onShareClick = onShareSummary,
                )
            }

            item(key = "earnings_hero") {
                val subtitle = if (summary.daysWithMilk > 0) {
                    "${formatQuantity(summary.totalLitres)} L across ${summary.daysWithMilk} days"
                } else null
                HeroStatCard(
                    label = stringResource(R.string.earnings_this_month),
                    amountText = formatInr(summary.earnings),
                    subtitle = subtitle,
                    modifier = Modifier.testTag("summary_hero_earnings"),
                )
            }

            item(key = "avg_rate_breakdown") {
                AvgRateBreakdownCard(summary = summary)
            }

            item(key = "bento_metrics_grid") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MetricBentoCard(
                            label = stringResource(R.string.total_litres),
                            value = formatQuantity(summary.totalLitres),
                            subtitle = if (summary.daysWithMilk > 0) {
                                stringResource(
                                    R.string.avg_litres_per_day_fmt,
                                    formatQuantity(summary.avgLitresPerDay),
                                )
                            } else {
                                null
                            },
                            icon = Icons.Rounded.WaterDrop,
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("metric_total_litres"),
                        )
                        MetricBentoCard(
                            label = stringResource(R.string.days_with_milk),
                            value = summary.daysWithMilk.toString(),
                            icon = Icons.Rounded.CalendarMonth,
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("metric_days_with_milk"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MetricBentoCard(
                            label = stringResource(R.string.morning_litres),
                            value = formatQuantity(summary.morningLitres),
                            icon = Icons.Rounded.WbSunny,
                            accentColor = milkColors.morningAccent,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("metric_morning_litres"),
                        )
                        MetricBentoCard(
                            label = stringResource(R.string.evening_litres),
                            value = formatQuantity(summary.eveningLitres),
                            icon = Icons.Rounded.NightsStay,
                            accentColor = milkColors.eveningAccent,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("metric_evening_litres"),
                        )
                    }
                }
            }

            if (summary.totalLitres > 0.0) {
                item(key = "shift_split_bar") {
                    ShiftSplitCard(
                        morningLitres = summary.morningLitres,
                        eveningLitres = summary.eveningLitres,
                    )
                }
            }

            item(key = "day_by_day_list") {
                Column(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.day_by_day_header),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, milkColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (summary.records.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalDrink,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                    modifier = Modifier.size(28.dp),
                                )
                                Text(
                                    text = stringResource(R.string.no_month_records),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                summary.records.forEachIndexed { index, record ->
                                    MilkRecordDayRow(
                                        record = record,
                                        showDivider = index < summary.records.lastIndex,
                                        onClick = {
                                            CalendarDate.parseIso(record.dateKey)?.let(onOpenDay)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.footer_credit),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AvgRateBreakdownCard(
    summary: MonthSummary,
    modifier: Modifier = Modifier,
) {
    val milkColors = LocalMilkColors.current

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, milkColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("avg_rate_breakdown_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ShowChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.avg_rate_breakdown_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AvgRateColumn(
                    label = stringResource(R.string.avg_rate_morning),
                    rateValue = if (summary.morningLitres > 0.0) {
                        formatInr(summary.morningAvgRatePerLitre)
                    } else {
                        "—"
                    },
                    amountSubtitle = if (summary.morningLitres > 0.0) {
                        formatInr(summary.morningAmount)
                    } else {
                        null
                    },
                    icon = Icons.Rounded.WbSunny,
                    accentColor = milkColors.morningAccent,
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("metric_morning_avg_rate"),
                )

                Box(
                    modifier = Modifier
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(milkColors.cardBorder),
                )

                AvgRateColumn(
                    label = stringResource(R.string.avg_rate_evening),
                    rateValue = if (summary.eveningLitres > 0.0) {
                        formatInr(summary.eveningAvgRatePerLitre)
                    } else {
                        "—"
                    },
                    amountSubtitle = if (summary.eveningLitres > 0.0) {
                        formatInr(summary.eveningAmount)
                    } else {
                        null
                    },
                    icon = Icons.Rounded.NightsStay,
                    accentColor = milkColors.eveningAccent,
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("metric_evening_avg_rate"),
                )

                Box(
                    modifier = Modifier
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(milkColors.cardBorder),
                )

                AvgRateColumn(
                    label = stringResource(R.string.avg_rate_total),
                    rateValue = if (summary.totalLitres > 0.0) {
                        formatInr(summary.avgRatePerLitre)
                    } else {
                        "—"
                    },
                    amountSubtitle = if (summary.totalLitres > 0.0) {
                        formatInr(summary.earnings)
                    } else {
                        null
                    },
                    icon = null,
                    accentColor = MaterialTheme.colorScheme.primary,
                    valueColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                        .testTag("metric_avg_rate"),
                )
            }
        }
    }
}

@Composable
private fun AvgRateColumn(
    label: String,
    rateValue: String,
    amountSubtitle: String?,
    icon: ImageVector?,
    accentColor: Color,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(vertical = 2.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (icon == null) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = rateValue,
            style = TabularNumberSmall.copy(fontSize = 15.sp),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (amountSubtitle != null) {
            Text(
                text = amountSubtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MetricBentoCard(
    label: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val milkColors = LocalMilkColors.current

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, milkColors.cardBorder),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                text = value,
                style = TabularNumberMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ShiftSplitCard(
    morningLitres: Double,
    eveningLitres: Double,
) {
    val milkColors = LocalMilkColors.current
    val total = (morningLitres + eveningLitres).coerceAtLeast(0.001)
    val morningRatio = (morningLitres / total).toFloat().coerceIn(0f, 1f)
    val morningPct = (morningRatio * 100f).roundToInt()
    val eveningPct = 100 - morningPct

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, milkColors.cardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.shift_split_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "AM $morningPct% · PM $eveningPct%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                horizontalArrangement = Arrangement.spacedBy(if (morningRatio > 0f && morningRatio < 1f) 3.dp else 0.dp),
            ) {
                if (morningRatio > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(morningRatio)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(milkColors.morningAccent)
                    )
                }
                if (1f - morningRatio > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(1f - morningRatio)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(milkColors.eveningAccent)
                    )
                }
            }
        }
    }
}
