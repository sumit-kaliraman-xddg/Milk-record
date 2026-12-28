package com.example.data

import androidx.annotation.Keep
import com.example.ui.theme.ThemeMode
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong

const val DEFAULT_RATE_MULTIPLIER = 0.93

@Keep
@IgnoreExtraProperties
data class FatEntry(
    val litre: Double = 0.0,
    val fat: Double = 0.0,
) {
    fun amount(rateMultiplier: Double): Double = round2(litre * fat * rateMultiplier)

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "litre" to litre,
        "fat" to fat,
    )
}

@Keep
@IgnoreExtraProperties
data class MilkRecord(
    @DocumentId val id: String = "",
    val dateKey: String = "",
    val yearMonth: String = "",
    val rateMultiplier: Double = DEFAULT_RATE_MULTIPLIER,
    val morningEntries: List<FatEntry> = emptyList(),
    val eveningEntries: List<FatEntry> = emptyList(),
    val morningLitres: Double = 0.0,
    val eveningLitres: Double = 0.0,
    val totalLitres: Double = 0.0,
    val morningAmount: Double = 0.0,
    val eveningAmount: Double = 0.0,
    val totalAmount: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

enum class PaymentMode(val label: String) {
    CASH("Cash"),
    UPI("UPI"),
    BANK_TRANSFER("Bank Transfer"),
    CHEQUE("Cheque");

    companion object {
        fun fromLabel(raw: String?): PaymentMode =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) } ?: CASH
    }
}

@Keep
@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val id: String = "",
    val dateKey: String = "",
    val amount: Double = 0.0,
    val mode: String = PaymentMode.CASH.label,
    val note: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class DateRateOverride(
    val startDate: String = "",
    val endDate: String = "",
    val rate: Double = DEFAULT_RATE_MULTIPLIER,
) {
    fun matches(dateKey: String): Boolean {
        if (startDate.length != 10 || endDate.length != 10 || dateKey.length != 10) return false
        return dateKey >= startDate && dateKey <= endDate
    }

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "startDate" to startDate,
        "endDate" to endDate,
        "rate" to rate,
    )

    fun displayRange(): String {
        val s = CalendarDate.parseIso(startDate)?.formatLong() ?: startDate
        val e = CalendarDate.parseIso(endDate)?.formatLong() ?: endDate
        return if (startDate == endDate) s else "$s – $e"
    }
}

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val rateMultiplier: Double = DEFAULT_RATE_MULTIPLIER,
    val dairyName: String? = null,
    val themeMode: String = ThemeMode.DARK.name,
    val rateOverrides: List<DateRateOverride> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun resolvedThemeMode(): ThemeMode =
        ThemeMode.entries.firstOrNull { it.name == themeMode } ?: ThemeMode.DARK

    fun rateForDate(dateKey: String): Double {
        val matching = rateOverrides.lastOrNull { it.matches(dateKey) && it.rate > 0.0 }
        return matching?.rate ?: rateMultiplier.takeIf { it > 0.0 } ?: DEFAULT_RATE_MULTIPLIER
    }

    fun hasCustomRateForDate(dateKey: String): Boolean =
        rateOverrides.any { it.matches(dateKey) && it.rate > 0.0 }
}

@Keep
@IgnoreExtraProperties
data class AppReleaseInfo(
    val latestVersionCode: Long = 0L,
    val latestVersionName: String = "",
    val downloadUrl: String = "",
    val releaseNotes: String = "",
    val forceUpdate: Boolean = false,
) {
    fun isSafeDownloadUrl(): Boolean {
        val trimmed = downloadUrl.trim()
        return trimmed.startsWith("https://", ignoreCase = true) && trimmed.length > 8
    }

    fun isNewerThan(currentVersionName: String, currentVersionCode: Long): Boolean {
        if (!isSafeDownloadUrl()) return false
        return if (latestVersionName.isNotBlank()) {
            GitHubUpdateChecker.isVersionNewer(latestVersionName, currentVersionName)
        } else {
            latestVersionCode > currentVersionCode
        }
    }
}

data class CalendarDate(
    val year: Int,
    val month: Int, // 1..12
    val day: Int,   // 1..31
) : Comparable<CalendarDate> {

    override fun compareTo(other: CalendarDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    fun toIsoKey(): String =
        String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    fun toYearMonthKey(): String =
        String.format(Locale.US, "%04d-%02d", year, month)

    fun formatSlash(): String =
        String.format(Locale.US, "%02d/%02d/%04d", day, month, year)

    fun formatLong(): String {
        val cal = toLocalCalendar()
        return SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(cal.time)
    }

    fun formatDaySubtitle(): String {
        val cal = toLocalCalendar()
        return SimpleDateFormat("EEEE, d MMM", Locale.ENGLISH).format(cal.time)
    }

    fun formatMonthYear(): String {
        val cal = toLocalCalendar()
        return SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(cal.time)
    }

    fun plusDays(days: Int): CalendarDate {
        val cal = toLocalCalendar()
        cal.add(Calendar.DAY_OF_MONTH, days)
        return fromCalendar(cal)
    }

    fun plusMonths(months: Int): CalendarDate {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, month - 1, 1)
            add(Calendar.MONTH, months)
        }
        return fromCalendar(cal)
    }

    fun toUtcMillis(): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day, 0, 0, 0)
        }
        return cal.timeInMillis
    }

    private fun toLocalCalendar(): Calendar = Calendar.getInstance().apply {
        clear()
        set(year, month - 1, day, 12, 0, 0)
    }

    companion object {
        fun today(): CalendarDate = fromCalendar(Calendar.getInstance())

        fun fromCalendar(cal: Calendar): CalendarDate = CalendarDate(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH),
        )

        fun fromUtcMillis(millis: Long): CalendarDate {
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                timeInMillis = millis
            }
            return fromCalendar(cal)
        }

        fun parseIso(key: String): CalendarDate? {
            val parts = key.split("-")
            if (parts.size != 3) return null
            val y = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            val d = parts[2].toIntOrNull() ?: return null
            if (m !in 1..12 || d !in 1..31) return null
            return CalendarDate(y, m, d)
        }
    }
}

data class MonthSummary(
    val monthDate: CalendarDate,
    val earnings: Double,
    val totalLitres: Double,
    val avgRatePerLitre: Double,
    val morningLitres: Double,
    val eveningLitres: Double,
    val daysWithMilk: Int,
    val avgLitresPerDay: Double,
    val records: List<MilkRecord>,
    val morningAmount: Double = 0.0,
    val eveningAmount: Double = 0.0,
    val morningAvgRatePerLitre: Double = 0.0,
    val eveningAvgRatePerLitre: Double = 0.0,
)

fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

fun formatInr(amount: Double): String {
    val isNegative = amount < -0.005
    val absVal = abs(round2(amount))
    val whole = absVal.toLong()
    val paise = ((absVal - whole) * 100.0).roundToLong()
    val formattedWhole = formatIndianInteger(whole)
    val sign = if (isNegative) "-" else ""
    return String.format(Locale.US, "%s₹%s.%02d", sign, formattedWhole, paise)
}

private fun formatIndianInteger(value: Long): String {
    val raw = value.toString()
    if (raw.length <= 3) return raw
    val last3 = raw.takeLast(3)
    val rest = raw.dropLast(3)
    val grouped = StringBuilder()
    var i = rest.length
    while (i > 0) {
        val start = maxOf(0, i - 2)
        if (grouped.isNotEmpty()) grouped.insert(0, ",")
        grouped.insert(0, rest.substring(start, i))
        i = start
    }
    return "$grouped,$last3"
}

fun formatQuantity(value: Double, maxDecimals: Int = 2): String {
    val rounded = round2(value)
    if (abs(rounded) < 0.0001) return "0"
    val pattern = if (maxDecimals <= 1) "0.#" else "0.##"
    val formatter = DecimalFormat(pattern, DecimalFormatSymbols(Locale.US))
    return formatter.format(rounded)
}

fun formatRate(rate: Double): String {
    val formatter = DecimalFormat("0.####", DecimalFormatSymbols(Locale.US))
    return formatter.format(rate)
}
