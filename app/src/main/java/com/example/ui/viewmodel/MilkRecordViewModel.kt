package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AppReleaseInfo
import com.example.data.CalendarDate
import com.example.data.DEFAULT_RATE_MULTIPLIER
import com.example.data.DateRateOverride
import com.example.data.FatEntry
import com.example.data.MilkRecord
import com.example.data.MilkRepository
import com.example.data.MonthSummary
import com.example.data.PaymentMode
import com.example.data.PaymentRecord
import com.example.data.UserSettings
import com.example.data.formatInr
import com.example.data.formatQuantity
import com.example.data.formatRate
import com.example.data.round2
import com.example.export.ExportReportData
import com.example.export.ExportScope
import com.example.ui.theme.ThemeMode
import kotlin.math.abs
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

enum class AppTab {
    TODAY,
    SUMMARY,
    PAYMENTS,
}

sealed interface StreamState<out T> {
    data object Loading : StreamState<Nothing>
    data class Success<T>(val data: T) : StreamState<T>
    data class Error(val message: String) : StreamState<Nothing>
}

data class FatInputRow(
    val id: Long,
    val litreText: String = "",
    val fatText: String = "",
) {
    val litre: Double get() = litreText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val fat: Double get() = fatText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    fun pricePerLitre(rateMultiplier: Double): Double = round2(fat * rateMultiplier)
    fun amount(rateMultiplier: Double): Double = round2(litre * fat * rateMultiplier)
}

data class DayDraftState(
    val date: CalendarDate = CalendarDate.today(),
    val morningRows: List<FatInputRow> = listOf(FatInputRow(1L)),
    val eveningRows: List<FatInputRow> = listOf(FatInputRow(2L)),
    val hasUnsavedChanges: Boolean = false,
    val isSaving: Boolean = false,
    val loadedFromKey: String? = null,
) {
    val morningLitres: Double get() = round2(morningRows.sumOf { it.litre })
    val eveningLitres: Double get() = round2(eveningRows.sumOf { it.litre })
    val totalLitres: Double get() = round2(morningLitres + eveningLitres)

    fun morningAmount(rate: Double): Double = round2(morningRows.sumOf { it.litre * it.fat * rate })
    fun eveningAmount(rate: Double): Double = round2(eveningRows.sumOf { it.litre * it.fat * rate })
    fun totalAmount(rate: Double): Double = round2(morningAmount(rate) + eveningAmount(rate))

    val hasAnyInput: Boolean
        get() = morningRows.any { it.litre > 0.0 || it.fat > 0.0 } ||
            eveningRows.any { it.litre > 0.0 || it.fat > 0.0 }
}

data class PaymentDraftState(
    val date: CalendarDate = CalendarDate.today(),
    val amountText: String = "",
    val mode: PaymentMode = PaymentMode.CASH,
    val noteText: String = "",
    val isSubmitting: Boolean = false,
)

data class MilkUiSnapshot(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val settings: UserSettings = UserSettings(),
    val allRecords: List<MilkRecord> = emptyList(),
    val recentRecords: List<MilkRecord> = emptyList(),
    val allPayments: List<PaymentRecord> = emptyList(),
    val selectedMonth: CalendarDate = CalendarDate.today(),
    val monthSummary: MonthSummary = MonthSummary(
        monthDate = CalendarDate.today(),
        earnings = 0.0,
        totalLitres = 0.0,
        avgRatePerLitre = 0.0,
        morningLitres = 0.0,
        eveningLitres = 0.0,
        daysWithMilk = 0,
        avgLitresPerDay = 0.0,
        records = emptyList(),
    ),
    val totalEarnedAllTime: Double = 0.0,
    val totalReceivedAllTime: Double = 0.0,
    val balanceDue: Double = 0.0,
)

class MilkRecordViewModel(
    private val repository: MilkRepository,
    private val currentUserId: String,
) : ViewModel() {

    private val rowIdGen = AtomicLong(10L)
    private fun nextRowId(): Long = rowIdGen.incrementAndGet()

    private val saveMutex = Mutex()
    private val confirmedRemoteKeys = mutableSetOf<String>()
    private var draftVersion: Long = 0L
    private var autoSaveJob: Job? = null

    private val _selectedTab = MutableStateFlow(AppTab.TODAY)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _selectedMonth = MutableStateFlow(
        CalendarDate.today().copy(day = 1)
    )
    val selectedMonth: StateFlow<CalendarDate> = _selectedMonth.asStateFlow()

    private val _dayDraft = MutableStateFlow(
        DayDraftState(
            date = CalendarDate.today(),
            morningRows = listOf(FatInputRow(nextRowId())),
            eveningRows = listOf(FatInputRow(nextRowId())),
        )
    )
    val dayDraft: StateFlow<DayDraftState> = _dayDraft.asStateFlow()

    private val _paymentDraft = MutableStateFlow(PaymentDraftState())
    val paymentDraft: StateFlow<PaymentDraftState> = _paymentDraft.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _manualReleaseOverride = MutableStateFlow<AppReleaseInfo?>(null)
    private val _dismissedUpdateVersion = MutableStateFlow<Long?>(null)
    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val releaseFlow: StateFlow<AppReleaseInfo?> =
        repository.observeLatestRelease(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Update check listener skipped", firestoreError ?: error)
                emit(null)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = null,
            )

    val availableUpdate: StateFlow<AppReleaseInfo?> = combine(
        releaseFlow,
        _manualReleaseOverride,
    ) { live, manual ->
        val candidate = when {
            live == null -> manual
            manual == null -> live
            live.latestVersionCode >= manual.latestVersionCode -> live
            else -> manual
        }
        val currentCode = BuildConfig.VERSION_CODE.toLong()
        candidate?.takeIf { it.isNewerThan(currentCode) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = null,
    )

    val showUpdateDialog: StateFlow<Boolean> = combine(
        availableUpdate,
        _dismissedUpdateVersion,
    ) { update, dismissedCode ->
        update != null && (update.forceUpdate || dismissedCode != update.latestVersionCode)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = false,
    )

    private val recordsFlow: StateFlow<StreamState<List<MilkRecord>>> =
        repository.observeMilkRecords(currentUserId)
            .map<List<MilkRecord>, StreamState<List<MilkRecord>>> { StreamState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing milk records", rootError)
                emit(StreamState.Error(rootError.localizedMessage ?: "Unable to sync milk records"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = StreamState.Loading,
            )

    private val paymentsFlow: StateFlow<StreamState<List<PaymentRecord>>> =
        repository.observePayments(currentUserId)
            .map<List<PaymentRecord>, StreamState<List<PaymentRecord>>> { StreamState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing payments", rootError)
                emit(StreamState.Error(rootError.localizedMessage ?: "Unable to sync payments"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = StreamState.Loading,
            )

    private val settingsFlow: StateFlow<StreamState<UserSettings>> =
        repository.observeSettings(currentUserId)
            .map<UserSettings, StreamState<UserSettings>> { StreamState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing settings", rootError)
                emit(StreamState.Error(rootError.localizedMessage ?: "Unable to load settings"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = StreamState.Loading,
            )

    val uiSnapshot: StateFlow<MilkUiSnapshot> = combine(
        recordsFlow,
        paymentsFlow,
        settingsFlow,
        _selectedMonth,
    ) { recState, payState, setState, monthDate ->
        val isLoading = recState is StreamState.Loading &&
            payState is StreamState.Loading &&
            setState is StreamState.Loading
        val errorMessage = (recState as? StreamState.Error)?.message
            ?: (payState as? StreamState.Error)?.message
            ?: (setState as? StreamState.Error)?.message

        val records = (recState as? StreamState.Success)?.data ?: emptyList()
        val payments = (payState as? StreamState.Success)?.data ?: emptyList()
        val settings = (setState as? StreamState.Success)?.data ?: UserSettings()

        val ymKey = monthDate.toYearMonthKey()
        val monthRecords = records
            .filter { it.yearMonth == ymKey }
            .sortedByDescending { it.dateKey }

        val monthEarnings = round2(monthRecords.sumOf { it.totalAmount })
        val monthMorning = round2(monthRecords.sumOf { it.morningLitres })
        val monthEvening = round2(monthRecords.sumOf { it.eveningLitres })
        val monthMorningAmount = round2(monthRecords.sumOf { it.morningAmount })
        val monthEveningAmount = round2(monthRecords.sumOf { it.eveningAmount })
        val monthLitres = round2(monthRecords.sumOf { it.totalLitres })
        val daysWithMilk = monthRecords.count { it.totalLitres > 0.0 }
        val avgRate = if (monthLitres > 0.0) round2(monthEarnings / monthLitres) else 0.0
        val morningAvgRate = if (monthMorning > 0.0) round2(monthMorningAmount / monthMorning) else 0.0
        val eveningAvgRate = if (monthEvening > 0.0) round2(monthEveningAmount / monthEvening) else 0.0
        val avgLitresPerDay = if (daysWithMilk > 0) round2(monthLitres / daysWithMilk) else 0.0

        val totalEarned = round2(records.sumOf { it.totalAmount })
        val totalReceived = round2(payments.sumOf { it.amount })
        val balanceDue = round2(totalEarned - totalReceived)

        MilkUiSnapshot(
            isLoading = isLoading,
            errorMessage = errorMessage,
            settings = settings,
            allRecords = records,
            recentRecords = records.take(14),
            allPayments = payments,
            selectedMonth = monthDate,
            monthSummary = MonthSummary(
                monthDate = monthDate,
                earnings = monthEarnings,
                totalLitres = monthLitres,
                avgRatePerLitre = avgRate,
                morningLitres = monthMorning,
                eveningLitres = monthEvening,
                daysWithMilk = daysWithMilk,
                avgLitresPerDay = avgLitresPerDay,
                records = monthRecords,
                morningAmount = monthMorningAmount,
                eveningAmount = monthEveningAmount,
                morningAvgRatePerLitre = morningAvgRate,
                eveningAvgRatePerLitre = eveningAvgRate,
            ),
            totalEarnedAllTime = totalEarned,
            totalReceivedAllTime = totalReceived,
            balanceDue = balanceDue,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = MilkUiSnapshot(),
    )

    init {
        viewModelScope.launch {
            recordsFlow.collect { state ->
                if (state is StreamState.Success) {
                    val keys = state.data.mapTo(HashSet()) { it.dateKey }
                    saveMutex.withLock {
                        confirmedRemoteKeys.clear()
                        confirmedRemoteKeys.addAll(keys)
                    }
                    val current = _dayDraft.value
                    val key = current.date.toIsoKey()
                    if (!current.hasUnsavedChanges) {
                        val remote = state.data.firstOrNull { it.dateKey == key }
                        val sameAsCurrent = current.loadedFromKey == key &&
                            entriesMatch(current.morningRows, remote?.morningEntries.orEmpty()) &&
                            entriesMatch(current.eveningRows, remote?.eveningEntries.orEmpty())
                        if (!sameAsCurrent) {
                            applyRemoteRecordToDraft(current.date, remote)
                        }
                    }
                }
            }
        }
    }

    private fun entriesMatch(rows: List<FatInputRow>, entries: List<FatEntry>): Boolean {
        val draftEntries = rows
            .filter { it.litre > 0.0 || it.fat > 0.0 }
            .map { FatEntry(litre = round2(it.litre), fat = round2(it.fat)) }
        val remoteEntries = entries
            .filter { it.litre > 0.0 || it.fat > 0.0 }
            .map { FatEntry(litre = round2(it.litre), fat = round2(it.fat)) }
        return draftEntries == remoteEntries
    }

    fun selectTab(tab: AppTab) {
        if (_selectedTab.value == AppTab.TODAY && tab != AppTab.TODAY) {
            flushAutoSave()
        }
        _selectedTab.value = tab
    }

    fun selectDate(date: CalendarDate, switchToTodayTab: Boolean = false) {
        val current = _dayDraft.value
        if (current.date.toIsoKey() != date.toIsoKey()) {
            flushAutoSave()
        }
        val records = (recordsFlow.value as? StreamState.Success)?.data ?: emptyList()
        val remote = records.firstOrNull { it.dateKey == date.toIsoKey() }
        applyRemoteRecordToDraft(date, remote)
        if (switchToTodayTab) {
            _selectedTab.value = AppTab.TODAY
        }
    }

    fun shiftDate(deltaDays: Int) {
        selectDate(_dayDraft.value.date.plusDays(deltaDays))
    }

    fun shiftMonth(deltaMonths: Int) {
        _selectedMonth.update { it.plusMonths(deltaMonths) }
    }

    private fun applyRemoteRecordToDraft(date: CalendarDate, record: MilkRecord?) {
        autoSaveJob?.cancel()
        autoSaveJob = null
        draftVersion++
        val morningRows = if (record != null && record.morningEntries.isNotEmpty()) {
            record.morningEntries.map { entry ->
                FatInputRow(
                    id = nextRowId(),
                    litreText = if (entry.litre > 0.0) formatQuantity(entry.litre) else "",
                    fatText = if (entry.fat > 0.0) formatQuantity(entry.fat) else "",
                )
            }
        } else {
            listOf(FatInputRow(nextRowId()))
        }
        val eveningRows = if (record != null && record.eveningEntries.isNotEmpty()) {
            record.eveningEntries.map { entry ->
                FatInputRow(
                    id = nextRowId(),
                    litreText = if (entry.litre > 0.0) formatQuantity(entry.litre) else "",
                    fatText = if (entry.fat > 0.0) formatQuantity(entry.fat) else "",
                )
            }
        } else {
            listOf(FatInputRow(nextRowId()))
        }
        _dayDraft.value = DayDraftState(
            date = date,
            morningRows = morningRows,
            eveningRows = eveningRows,
            hasUnsavedChanges = false,
            isSaving = false,
            loadedFromKey = date.toIsoKey(),
        )
    }

    fun updateMorningRow(rowId: Long, litreText: String? = null, fatText: String? = null) {
        draftVersion++
        _dayDraft.update { draft ->
            draft.copy(
                morningRows = draft.morningRows.map { row ->
                    if (row.id == rowId) {
                        row.copy(
                            litreText = litreText?.let(::sanitizeDecimalInput) ?: row.litreText,
                            fatText = fatText?.let(::sanitizeDecimalInput) ?: row.fatText,
                        )
                    } else row
                },
                hasUnsavedChanges = true,
            )
        }
        scheduleAutoSave()
    }

    fun updateEveningRow(rowId: Long, litreText: String? = null, fatText: String? = null) {
        draftVersion++
        _dayDraft.update { draft ->
            draft.copy(
                eveningRows = draft.eveningRows.map { row ->
                    if (row.id == rowId) {
                        row.copy(
                            litreText = litreText?.let(::sanitizeDecimalInput) ?: row.litreText,
                            fatText = fatText?.let(::sanitizeDecimalInput) ?: row.fatText,
                        )
                    } else row
                },
                hasUnsavedChanges = true,
            )
        }
        scheduleAutoSave()
    }

    fun addMorningRow() {
        draftVersion++
        _dayDraft.update { draft ->
            if (draft.morningRows.size >= 20) return@update draft
            draft.copy(
                morningRows = draft.morningRows + FatInputRow(nextRowId()),
                hasUnsavedChanges = true,
            )
        }
    }

    fun removeMorningRow(rowId: Long) {
        draftVersion++
        _dayDraft.update { draft ->
            val updated = draft.morningRows.filterNot { it.id == rowId }
            draft.copy(
                morningRows = updated.ifEmpty { listOf(FatInputRow(nextRowId())) },
                hasUnsavedChanges = true,
            )
        }
        scheduleAutoSave()
    }

    fun addEveningRow() {
        draftVersion++
        _dayDraft.update { draft ->
            if (draft.eveningRows.size >= 20) return@update draft
            draft.copy(
                eveningRows = draft.eveningRows + FatInputRow(nextRowId()),
                hasUnsavedChanges = true,
            )
        }
    }

    fun removeEveningRow(rowId: Long) {
        draftVersion++
        _dayDraft.update { draft ->
            val updated = draft.eveningRows.filterNot { it.id == rowId }
            draft.copy(
                eveningRows = updated.ifEmpty { listOf(FatInputRow(nextRowId())) },
                hasUnsavedChanges = true,
            )
        }
        scheduleAutoSave()
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(AUTO_SAVE_DEBOUNCE_MS)
            persistCurrentDraft(showToast = false, allowDeleteIfEmpty = false)
        }
    }

    fun flushAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = null
        val draft = _dayDraft.value
        if (!draft.hasUnsavedChanges) return
        val versionSnapshot = draftVersion
        val rate = uiSnapshot.value.settings.rateForDate(draft.date.toIsoKey())
        viewModelScope.launch {
            persistDraftSnapshot(
                draft = draft,
                versionSnapshot = versionSnapshot,
                rate = rate,
                showToast = false,
                allowDeleteIfEmpty = false,
            )
        }
    }

    fun clearCurrentDay() {
        autoSaveJob?.cancel()
        autoSaveJob = null
        val date = _dayDraft.value.date
        val key = date.toIsoKey()
        val records = (recordsFlow.value as? StreamState.Success)?.data ?: emptyList()
        val existsRemotely = records.any { it.dateKey == key } || confirmedRemoteKeys.contains(key)
        if (!existsRemotely) {
            applyRemoteRecordToDraft(date, null)
            return
        }
        viewModelScope.launch {
            _dayDraft.update { it.copy(isSaving = true) }
            val result = saveMutex.withLock {
                repository.deleteMilkRecord(currentUserId, key).also { res ->
                    if (res.isSuccess) {
                        confirmedRemoteKeys.remove(key)
                    }
                }
            }
            result.fold(
                onSuccess = {
                    applyRemoteRecordToDraft(date, null)
                    _snackbarEvents.tryEmit("Cleared record for ${date.formatLong()}")
                },
                onFailure = { err ->
                    _dayDraft.update { it.copy(isSaving = false) }
                    _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to clear day")
                }
            )
        }
    }

    fun saveCurrentDay() {
        autoSaveJob?.cancel()
        autoSaveJob = null
        viewModelScope.launch {
            persistCurrentDraft(showToast = true, allowDeleteIfEmpty = true)
        }
    }

    private suspend fun persistCurrentDraft(showToast: Boolean, allowDeleteIfEmpty: Boolean) {
        val draft = _dayDraft.value
        if (!draft.hasUnsavedChanges && !showToast) return
        val versionSnapshot = draftVersion
        val rate = uiSnapshot.value.settings.rateForDate(draft.date.toIsoKey())
        persistDraftSnapshot(
            draft = draft,
            versionSnapshot = versionSnapshot,
            rate = rate,
            showToast = showToast,
            allowDeleteIfEmpty = allowDeleteIfEmpty,
        )
    }

    private suspend fun persistDraftSnapshot(
        draft: DayDraftState,
        versionSnapshot: Long,
        rate: Double,
        showToast: Boolean,
        allowDeleteIfEmpty: Boolean,
    ) {
        val dateKey = draft.date.toIsoKey()
        val morningEntries = draft.morningRows
            .filter { it.litre > 0.0 || it.fat > 0.0 }
            .map { FatEntry(litre = round2(it.litre), fat = round2(it.fat)) }
        val eveningEntries = draft.eveningRows
            .filter { it.litre > 0.0 || it.fat > 0.0 }
            .map { FatEntry(litre = round2(it.litre), fat = round2(it.fat)) }

        if (morningEntries.isEmpty() && eveningEntries.isEmpty() && !allowDeleteIfEmpty) {
            // Avoid silently wiping a day while the user is temporarily clearing text to re-enter values.
            return
        }

        if (_dayDraft.value.loadedFromKey == dateKey) {
            _dayDraft.update { it.copy(isSaving = true) }
        }

        val result = saveMutex.withLock {
            val remoteList = (recordsFlow.value as? StreamState.Success)?.data ?: emptyList()
            val existsRemotely = confirmedRemoteKeys.contains(dateKey) ||
                remoteList.any { it.dateKey == dateKey }

            repository.saveMilkRecord(
                userId = currentUserId,
                date = draft.date,
                rateMultiplier = rate,
                morningEntries = morningEntries,
                eveningEntries = eveningEntries,
                existsRemotely = existsRemotely,
            ).also { res ->
                if (res.isSuccess) {
                    if (morningEntries.isEmpty() && eveningEntries.isEmpty()) {
                        confirmedRemoteKeys.remove(dateKey)
                    } else {
                        confirmedRemoteKeys.add(dateKey)
                    }
                }
            }
        }

        result.fold(
            onSuccess = {
                _dayDraft.update { current ->
                    if (current.loadedFromKey == dateKey) {
                        current.copy(
                            isSaving = false,
                            hasUnsavedChanges = if (draftVersion == versionSnapshot) false else current.hasUnsavedChanges,
                        )
                    } else {
                        current
                    }
                }
                if (showToast) {
                    _snackbarEvents.tryEmit("Saved ${draft.date.formatLong()}")
                }
            },
            onFailure = { err ->
                _dayDraft.update { current ->
                    if (current.loadedFromKey == dateKey) current.copy(isSaving = false) else current
                }
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Could not save milk record")
            }
        )
    }

    fun updatePaymentDate(date: CalendarDate) {
        _paymentDraft.update { it.copy(date = date) }
    }

    fun updatePaymentAmount(raw: String) {
        _paymentDraft.update { it.copy(amountText = sanitizeDecimalInput(raw)) }
    }

    fun updatePaymentMode(mode: PaymentMode) {
        _paymentDraft.update { it.copy(mode = mode) }
    }

    fun updatePaymentNote(note: String) {
        _paymentDraft.update { it.copy(noteText = note.take(160)) }
    }

    fun submitPayment() {
        val draft = _paymentDraft.value
        if (draft.isSubmitting) return
        val amount = draft.amountText.toDoubleOrNull()
        if (amount == null || amount <= 0.0) {
            _snackbarEvents.tryEmit("Please enter a valid payment amount")
            return
        }
        viewModelScope.launch {
            _paymentDraft.update { it.copy(isSubmitting = true) }
            val result = repository.addPayment(
                userId = currentUserId,
                date = draft.date,
                amount = amount,
                mode = draft.mode,
                note = draft.noteText,
            )
            result.fold(
                onSuccess = {
                    _paymentDraft.value = PaymentDraftState(
                        date = draft.date,
                        mode = draft.mode,
                    )
                    _snackbarEvents.tryEmit("Payment of ${formatInr(amount)} added")
                },
                onFailure = { err ->
                    _paymentDraft.update { it.copy(isSubmitting = false) }
                    _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to add payment")
                }
            )
        }
    }

    fun deletePayment(paymentId: String) {
        viewModelScope.launch {
            val result = repository.deletePayment(currentUserId, paymentId)
            result.fold(
                onSuccess = { _snackbarEvents.tryEmit("Payment removed") },
                onFailure = { err ->
                    _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to remove payment")
                }
            )
        }
    }

    fun saveSettings(
        rateMultiplier: Double,
        dairyName: String?,
        themeMode: ThemeMode,
        rateOverrides: List<DateRateOverride>,
    ) {
        if (rateMultiplier <= 0.0 || rateMultiplier > 100.0) {
            _snackbarEvents.tryEmit("Rate multiplier must be between 0.01 and 100")
            return
        }
        viewModelScope.launch {
            val result = repository.saveSettings(
                userId = currentUserId,
                rateMultiplier = rateMultiplier,
                dairyName = dairyName,
                themeMode = themeMode,
                rateOverrides = rateOverrides,
            )
            result.fold(
                onSuccess = {
                    val updatedSettings = UserSettings(
                        rateMultiplier = rateMultiplier,
                        dairyName = dairyName,
                        themeMode = themeMode.name,
                        rateOverrides = rateOverrides,
                    )
                    // Recalculate existing saved milk records whose effective rate changed
                    val existingRecords = (recordsFlow.value as? StreamState.Success)?.data ?: emptyList()
                    var recalculatedCount = 0
                    for (rec in existingRecords) {
                        val targetRate = updatedSettings.rateForDate(rec.dateKey)
                        if (abs(rec.rateMultiplier - targetRate) > 0.0001) {
                            val parsedDate = CalendarDate.parseIso(rec.dateKey) ?: continue
                            val updateRes = repository.saveMilkRecord(
                                userId = currentUserId,
                                date = parsedDate,
                                rateMultiplier = targetRate,
                                morningEntries = rec.morningEntries,
                                eveningEntries = rec.eveningEntries,
                                existsRemotely = true,
                            )
                            if (updateRes.isSuccess) recalculatedCount++
                        }
                    }
                    val message = if (recalculatedCount > 0) {
                        "Settings saved · Updated $recalculatedCount day(s)"
                    } else {
                        "Settings saved"
                    }
                    _snackbarEvents.tryEmit(message)
                },
                onFailure = { err ->
                    _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to save settings")
                }
            )
        }
    }

    fun buildExportReportData(scope: ExportScope): ExportReportData {
        val snap = uiSnapshot.value
        val records = when (scope) {
            ExportScope.MONTH -> snap.monthSummary.records
            ExportScope.ALL_TIME -> snap.allRecords
        }
        val scopedPayments = when (scope) {
            ExportScope.MONTH -> {
                val ym = snap.monthSummary.monthDate.toYearMonthKey()
                snap.allPayments.filter { it.dateKey.startsWith(ym) }
            }
            ExportScope.ALL_TIME -> snap.allPayments
        }
        val periodLabel = when (scope) {
            ExportScope.MONTH -> snap.monthSummary.monthDate.formatMonthYear()
            ExportScope.ALL_TIME -> "All Records"
        }
        val fileSlug = when (scope) {
            ExportScope.MONTH -> snap.monthSummary.monthDate.toYearMonthKey()
            ExportScope.ALL_TIME -> "All_${CalendarDate.today().toIsoKey()}"
        }
        val earnings = round2(records.sumOf { it.totalAmount })
        val morningL = round2(records.sumOf { it.morningLitres })
        val eveningL = round2(records.sumOf { it.eveningLitres })
        val morningAmt = round2(records.sumOf { it.morningAmount })
        val eveningAmt = round2(records.sumOf { it.eveningAmount })
        val totalL = round2(records.sumOf { it.totalLitres })
        val weightedFatSum = records.sumOf { rec ->
            (rec.morningEntries + rec.eveningEntries)
                .filter { it.litre > 0.0 && it.fat > 0.0 }
                .sumOf { it.litre * it.fat }
        }
        val weightedFatLitres = records.sumOf { rec ->
            (rec.morningEntries + rec.eveningEntries)
                .filter { it.litre > 0.0 && it.fat > 0.0 }
                .sumOf { it.litre }
        }
        val avgFat = if (weightedFatLitres > 0.0) round2(weightedFatSum / weightedFatLitres) else 0.0
        val days = records.count { it.totalLitres > 0.0 }
        val avgRate = if (totalL > 0.0) round2(earnings / totalL) else 0.0
        val avgPerDay = if (days > 0) round2(totalL / days) else 0.0

        return ExportReportData(
            periodLabel = periodLabel,
            fileSlug = fileSlug,
            dairyName = snap.settings.dairyName,
            defaultRate = snap.settings.rateMultiplier,
            records = records,
            payments = scopedPayments.sortedBy { it.dateKey },
            totalEarnings = earnings,
            totalLitres = totalL,
            morningLitres = morningL,
            eveningLitres = eveningL,
            morningAmount = morningAmt,
            eveningAmount = eveningAmt,
            avgFat = avgFat,
            avgRatePerLitre = avgRate,
            daysWithMilk = days,
            avgLitresPerDay = avgPerDay,
            allTimeEarned = snap.totalEarnedAllTime,
            allTimeReceived = snap.totalReceivedAllTime,
            balanceDue = snap.balanceDue,
        )
    }

    fun emitMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    fun dismissUpdateDialog() {
        val current = availableUpdate.value ?: return
        if (!current.forceUpdate) {
            _dismissedUpdateVersion.value = current.latestVersionCode
        }
    }

    fun openUpdateDialog() {
        if (availableUpdate.value != null) {
            _dismissedUpdateVersion.value = null
        }
    }

    fun checkForUpdatesManually() {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            val result = repository.fetchLatestRelease()
            _isCheckingUpdate.value = false
            result.fold(
                onSuccess = { info ->
                    val currentCode = BuildConfig.VERSION_CODE.toLong()
                    if (info != null && info.isNewerThan(currentCode)) {
                        _manualReleaseOverride.value = info
                        _dismissedUpdateVersion.value = null
                    } else if (info == null) {
                        _snackbarEvents.tryEmit("You're on the latest version (v${BuildConfig.VERSION_NAME})")
                    } else {
                        _manualReleaseOverride.value = null
                        _snackbarEvents.tryEmit("You're up to date (v${BuildConfig.VERSION_NAME})")
                    }
                },
                onFailure = {
                    _snackbarEvents.tryEmit("Couldn't check for updates right now")
                }
            )
        }
    }

    fun buildShareableSummary(scope: ExportScope): String {
        val data = buildExportReportData(scope)
        val header = data.dairyName?.takeIf { it.isNotBlank() }
            ?.let { "Milk Record — $it (${data.periodLabel})" }
            ?: "Milk Record — ${data.periodLabel}"
        val sb = StringBuilder()
        sb.appendLine(header)
        sb.appendLine("Earnings: ${formatInr(data.totalEarnings)}")
        sb.appendLine("Total Qty: ${formatQuantity(data.totalLitres)} L (${data.daysWithMilk} days)")
        sb.appendLine("Morning: ${formatQuantity(data.morningLitres)} L (${formatInr(data.morningAmount)})")
        sb.appendLine("Evening: ${formatQuantity(data.eveningLitres)} L (${formatInr(data.eveningAmount)})")
        sb.appendLine("Avg Fat: ${formatQuantity(data.avgFat)} | Avg Rate: ${formatInr(data.avgRatePerLitre)}/L")
        sb.appendLine("Default Rate Multiplier: ×${formatRate(data.defaultRate)}")

        val sortedRecords = data.records.sortedBy { it.dateKey }
        if (sortedRecords.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("DAY-BY-DAY DETAILS:")
            sortedRecords.forEach { rec ->
                val dateLabel = CalendarDate.parseIso(rec.dateKey)?.formatLong() ?: rec.dateKey
                sb.appendLine()
                sb.appendLine("[$dateLabel]  Rate ×${formatRate(rec.rateMultiplier)}")
                rec.morningEntries.forEach { e ->
                    val ratePerL = round2(e.fat * rec.rateMultiplier)
                    sb.appendLine(
                        "  M: ${formatQuantity(e.litre)} L | Fat ${formatQuantity(e.fat)} | ${formatInr(ratePerL)}/L | ${formatInr(e.amount(rec.rateMultiplier))}"
                    )
                }
                rec.eveningEntries.forEach { e ->
                    val ratePerL = round2(e.fat * rec.rateMultiplier)
                    sb.appendLine(
                        "  E: ${formatQuantity(e.litre)} L | Fat ${formatQuantity(e.fat)} | ${formatInr(ratePerL)}/L | ${formatInr(e.amount(rec.rateMultiplier))}"
                    )
                }
                val dayFatNum = (rec.morningEntries + rec.eveningEntries)
                    .filter { it.litre > 0.0 && it.fat > 0.0 }
                    .sumOf { it.litre * it.fat }
                val dayFatDen = (rec.morningEntries + rec.eveningEntries)
                    .filter { it.litre > 0.0 && it.fat > 0.0 }
                    .sumOf { it.litre }
                val dayAvgFat = if (dayFatDen > 0.0) round2(dayFatNum / dayFatDen) else 0.0
                sb.appendLine(
                    "  Total: ${formatQuantity(rec.totalLitres)} L | Avg Fat ${formatQuantity(dayAvgFat)} | ${formatInr(rec.totalAmount)}"
                )
            }
        }

        if (data.payments.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("PAYMENTS:")
            data.payments.forEach { p ->
                val dateLabel = CalendarDate.parseIso(p.dateKey)?.formatLong() ?: p.dateKey
                val note = p.note?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                sb.appendLine("• $dateLabel: ${formatInr(p.amount)} [${p.mode}]$note")
            }
        }

        sb.appendLine()
        sb.appendLine("All-Time Earned: ${formatInr(data.allTimeEarned)}")
        sb.appendLine("Total Received: ${formatInr(data.allTimeReceived)}")
        sb.appendLine("Balance Due: ${formatInr(data.balanceDue)}")
        return sb.toString()
    }

    private fun sanitizeDecimalInput(raw: String): String {
        val sb = StringBuilder()
        var hasDot = false
        for (ch in raw) {
            if (ch.isDigit()) {
                sb.append(ch)
            } else if (ch == '.' && !hasDot) {
                hasDot = true
                sb.append(ch)
            }
            if (sb.length >= 10) break
        }
        return sb.toString()
    }

    private companion object {
        const val TAG = "MilkRecordVM"
        const val STOP_TIMEOUT_MS = 5000L
        const val AUTO_SAVE_DEBOUNCE_MS = 750L
    }
}
