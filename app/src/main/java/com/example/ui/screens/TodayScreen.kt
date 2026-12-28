package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CalendarDate
import com.example.data.MilkRecord
import com.example.data.formatInr
import com.example.data.formatQuantity
import com.example.data.formatRate
import com.example.ui.components.DateNavigatorBar
import com.example.ui.components.MilkDatePickerDialog
import com.example.ui.components.MilkRecordDayRow
import com.example.ui.theme.LocalMilkColors
import com.example.ui.theme.TabularNumberMedium
import com.example.ui.theme.TabularNumberSmall
import com.example.ui.viewmodel.DayDraftState
import com.example.ui.viewmodel.FatInputRow
import kotlinx.coroutines.launch

@Composable
fun TodayScreen(
    draft: DayDraftState,
    rateMultiplier: Double,
    isCustomRateForDate: Boolean,
    recentRecords: List<MilkRecord>,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onSelectDate: (CalendarDate) -> Unit,
    onUpdateMorningRow: (Long, String?, String?) -> Unit,
    onAddMorningRow: () -> Unit,
    onRemoveMorningRow: (Long) -> Unit,
    onUpdateEveningRow: (Long, String?, String?) -> Unit,
    onAddEveningRow: () -> Unit,
    onRemoveEveningRow: (Long) -> Unit,
    onSaveDay: () -> Unit,
    onClearDay: () -> Unit,
    onRateBadgeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val milkColors = LocalMilkColors.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var showDatePicker by remember { mutableStateOf(false) }

    val morningAmount = draft.morningAmount(rateMultiplier)
    val eveningAmount = draft.eveningAmount(rateMultiplier)
    val totalAmount = draft.totalAmount(rateMultiplier)

    if (showDatePicker) {
        MilkDatePickerDialog(
            initialDate = draft.date,
            onDismiss = { showDatePicker = false },
            onDateSelected = { picked ->
                showDatePicker = false
                onSelectDate(picked)
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "date_navigator") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DateNavigatorBar(
                        date = draft.date,
                        onPrevDay = onPrevDay,
                        onNextDay = onNextDay,
                        onPickDate = { showDatePicker = true },
                        onJumpToday = { onSelectDate(CalendarDate.today()) },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isCustomRateForDate) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                1.dp,
                                if (isCustomRateForDate) MaterialTheme.colorScheme.primary
                                else milkColors.cardBorder
                            ),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onRateBadgeClick)
                                .testTag("rate_multiplier_pill"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = if (isCustomRateForDate) {
                                        stringResource(
                                            R.string.custom_rate_badge_fmt,
                                            formatRate(rateMultiplier)
                                        )
                                    } else {
                                        stringResource(
                                            R.string.rate_formula_fmt,
                                            formatRate(rateMultiplier)
                                        )
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isCustomRateForDate) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (draft.totalLitres > 0.0) {
                            Spacer(Modifier.width(10.dp))
                            TextButton(
                                onClick = onClearDay,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("clear_day_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.clear_day_action),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "morning_shift_card") {
                ShiftEntryCard(
                    title = stringResource(R.string.morning_label),
                    icon = Icons.Rounded.WbSunny,
                    accentColor = milkColors.morningAccent,
                    accentContainer = milkColors.morningContainer,
                    totalLitres = draft.morningLitres,
                    totalAmount = morningAmount,
                    rateMultiplier = rateMultiplier,
                    rows = draft.morningRows,
                    tagPrefix = "morning",
                    onUpdateRow = onUpdateMorningRow,
                    onAddRow = onAddMorningRow,
                    onRemoveRow = onRemoveMorningRow,
                )
            }

            item(key = "evening_shift_card") {
                ShiftEntryCard(
                    title = stringResource(R.string.evening_label),
                    icon = Icons.Rounded.NightsStay,
                    accentColor = milkColors.eveningAccent,
                    accentContainer = milkColors.eveningContainer,
                    totalLitres = draft.eveningLitres,
                    totalAmount = eveningAmount,
                    rateMultiplier = rateMultiplier,
                    rows = draft.eveningRows,
                    tagPrefix = "evening",
                    onUpdateRow = onUpdateEveningRow,
                    onAddRow = onAddEveningRow,
                    onRemoveRow = onRemoveEveningRow,
                )
            }

            item(key = "recent_days_section") {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.recent_days_header),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (recentRecords.isNotEmpty()) {
                            Text(
                                text = "${recentRecords.size} days",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, milkColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (recentRecords.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WaterDrop,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                    modifier = Modifier.size(28.dp),
                                )
                                Text(
                                    text = stringResource(R.string.no_recent_days),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                recentRecords.forEachIndexed { index, record ->
                                    MilkRecordDayRow(
                                        record = record,
                                        showDivider = index < recentRecords.lastIndex,
                                        onClick = {
                                            CalendarDate.parseIso(record.dateKey)?.let { date ->
                                                onSelectDate(date)
                                                scope.launch { listState.animateScrollToItem(0) }
                                            }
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
                            .padding(top = 6.dp),
                    )
                }
            }
        }

        // Sticky Bottom Save Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, milkColors.cardBorder),
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "${stringResource(R.string.litres_unit_fmt, formatQuantity(draft.totalLitres))} · ${draft.date.formatDaySubtitle()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (draft.hasUnsavedChanges) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(milkColors.morningAccent)
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = formatInr(totalAmount),
                        style = TabularNumberMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("day_total_amount_text"),
                    )
                }

                Spacer(Modifier.width(12.dp))

                val hasPending = draft.hasUnsavedChanges && draft.hasAnyInput
                val isAutoSaved = !draft.isSaving && !draft.hasUnsavedChanges && draft.hasAnyInput
                val statusBg by animateColorAsState(
                    targetValue = when {
                        draft.isSaving -> MaterialTheme.colorScheme.secondaryContainer
                        hasPending -> milkColors.morningContainer
                        isAutoSaved -> milkColors.syncPillBg
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    label = "autosave_bg",
                )
                val statusFg by animateColorAsState(
                    targetValue = when {
                        draft.isSaving -> MaterialTheme.colorScheme.onSecondaryContainer
                        hasPending -> milkColors.morningAccent
                        isAutoSaved -> milkColors.syncPillText
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    label = "autosave_fg",
                )
                val statusBorder = when {
                    draft.isSaving -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    hasPending -> milkColors.morningAccent.copy(alpha = 0.45f)
                    isAutoSaved -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    else -> milkColors.cardBorder
                }

                Surface(
                    shape = CircleShape,
                    color = statusBg,
                    border = BorderStroke(1.dp, statusBorder),
                    modifier = Modifier
                        .height(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = hasPending && !draft.isSaving, onClick = onSaveDay)
                        .testTag("auto_save_status_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when {
                            draft.isSaving -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = statusFg,
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = stringResource(R.string.auto_saving_status),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = statusFg,
                                    maxLines = 1,
                                )
                            }

                            hasPending -> {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = statusFg,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = stringResource(R.string.auto_save_pending_status),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = statusFg,
                                    maxLines = 1,
                                )
                            }

                            isAutoSaved -> {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = statusFg,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = stringResource(R.string.auto_saved_status),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = statusFg,
                                    maxLines = 1,
                                )
                            }

                            else -> {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDone,
                                    contentDescription = null,
                                    tint = statusFg,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = stringResource(R.string.auto_save_on),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                    color = statusFg,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShiftEntryCard(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    accentContainer: Color,
    totalLitres: Double,
    totalAmount: Double,
    rateMultiplier: Double,
    rows: List<FatInputRow>,
    tagPrefix: String,
    onUpdateRow: (Long, String?, String?) -> Unit,
    onAddRow: () -> Unit,
    onRemoveRow: (Long) -> Unit,
) {
    val milkColors = LocalMilkColors.current

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, milkColors.cardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accentContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (totalLitres > 0.0) {
                            Text(
                                text = stringResource(
                                    R.string.litres_short_fmt,
                                    formatQuantity(totalLitres)
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = accentColor,
                            )
                        }
                    }
                }

                Text(
                    text = formatInr(totalAmount),
                    style = TabularNumberMedium,
                    color = if (totalAmount > 0.0) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("${tagPrefix}_total_text"),
                )
            }

            // Fat Input Rows
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEachIndexed { idx, row ->
                    key(row.id) {
                        FatInputRowView(
                            row = row,
                            rateMultiplier = rateMultiplier,
                            showLabels = idx == 0,
                            canRemove = rows.size > 1,
                            tagPrefix = "${tagPrefix}_row_$idx",
                            onLitreChange = { onUpdateRow(row.id, it, null) },
                            onFatChange = { onUpdateRow(row.id, null, it) },
                            onRemove = { onRemoveRow(row.id) },
                        )
                    }
                }
            }

            // Add another fat button
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onAddRow)
                    .testTag("${tagPrefix}_add_fat_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.add_another_fat),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun FatInputRowView(
    row: FatInputRow,
    rateMultiplier: Double,
    showLabels: Boolean,
    canRemove: Boolean,
    tagPrefix: String,
    onLitreChange: (String) -> Unit,
    onFatChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val hasLitre = row.litre > 0.0
    val hasFat = row.fat > 0.0
    val rowTotal = row.amount(rateMultiplier)
    val perLitrePrice = row.pricePerLitre(rateMultiplier)
    val showPerLitreCaption = hasLitre && hasFat
    val compactInputStyle = TabularNumberSmall.copy(
        fontSize = 16.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    )

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (showLabels) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.litre_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(0.92f),
                )
                Text(
                    text = stringResource(R.string.fat_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(0.86f),
                )
                Text(
                    text = stringResource(R.string.price_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier.weight(1.22f),
                )
                if (canRemove) {
                    Spacer(Modifier.width(48.dp))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NumericWellField(
                value = row.litreText,
                onValueChange = onLitreChange,
                placeholder = "0",
                suffix = "L",
                horizontalPadding = 10.dp,
                textStyle = compactInputStyle,
                modifier = Modifier
                    .weight(0.92f)
                    .testTag("${tagPrefix}_litre_input"),
            )
            NumericWellField(
                value = row.fatText,
                onValueChange = onFatChange,
                placeholder = "0",
                suffix = null,
                horizontalPadding = 10.dp,
                textStyle = compactInputStyle,
                modifier = Modifier
                    .weight(0.86f)
                    .testTag("${tagPrefix}_fat_input"),
            )
            CalculatedPriceWell(
                hasValue = hasFat,
                priceText = when {
                    hasLitre && hasFat -> formatInr(rowTotal)
                    hasFat -> formatInr(perLitrePrice)
                    else -> formatInr(0.0)
                },
                suffix = if (!hasLitre && hasFat) stringResource(R.string.per_litre_suffix) else null,
                modifier = Modifier
                    .weight(1.22f)
                    .testTag("${tagPrefix}_price_text"),
            )
            if (canRemove) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("${tagPrefix}_remove_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.remove_entry_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showPerLitreCaption,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = if (canRemove) 54.dp else 2.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = stringResource(
                        R.string.fat_rate_per_litre_fmt,
                        formatInr(perLitrePrice)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CalculatedPriceWell(
    hasValue: Boolean,
    priceText: String,
    suffix: String?,
    modifier: Modifier = Modifier,
) {
    val milkColors = LocalMilkColors.current
    val bgColor by animateColorAsState(
        targetValue = if (hasValue) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
        },
        label = "price_well_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (hasValue) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        } else {
            milkColors.inputWellBorder
        },
        label = "price_well_border",
    )
    val contentColor by animateColorAsState(
        targetValue = if (hasValue) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        },
        label = "price_well_text",
    )

    val priceFontSize = when {
        priceText.length >= 11 -> 12.sp
        priceText.length >= 9 -> 13.5.sp
        else -> 15.sp
    }

    Box(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            Text(
                text = priceText,
                style = TabularNumberSmall.copy(
                    fontSize = priceFontSize,
                    lineHeight = 18.sp,
                    fontWeight = if (hasValue) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = (-0.3).sp,
                ),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (suffix != null) {
                Text(
                    text = suffix,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.sp,
                    ),
                    color = contentColor.copy(alpha = 0.75f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
fun NumericWellField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    suffix: String?,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 14.dp,
    textStyle: TextStyle = TabularNumberMedium,
) {
    val milkColors = LocalMilkColors.current
    var isFocused by remember { mutableStateOf(false) }
    val borderColor = if (isFocused) MaterialTheme.colorScheme.primary else milkColors.inputWellBorder

    Box(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(milkColors.inputWell)
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(14.dp),
            )
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = textStyle.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused },
                )
            }
            if (suffix != null) {
                Text(
                    text = suffix,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                )
            }
        }
    }
}
