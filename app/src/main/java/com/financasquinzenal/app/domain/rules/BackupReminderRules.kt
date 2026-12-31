package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.FinanceUiState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

const val BACKUP_REMINDER_INTERVAL_DAYS = 7L
const val BACKUP_REMINDER_SNOOZE_DAYS = 7L

private val BACKUP_DATE_BR_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)

data class BackupReminderStatus(
    val shouldShowBanner: Boolean,
    val lastBackupDate: LocalDate?,
    val daysSinceLastBackup: Long?,
    val isSnoozed: Boolean,
    val snoozedUntil: LocalDate?,
    val hasUserData: Boolean
)

private fun parseIsoDateOrNull(raw: String): LocalDate? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return runCatching { LocalDate.parse(trimmed) }.getOrNull()
}

fun evaluateBackupReminderStatus(
    state: FinanceUiState,
    hoje: LocalDate = LocalDate.now()
): BackupReminderStatus {
    val hasUserData = state.transactions.isNotEmpty() ||
        state.fixedBills.isNotEmpty() ||
        state.fixedIncomes.isNotEmpty() ||
        state.goals.isNotEmpty() ||
        state.customCategories.isNotEmpty()
    val lastBackupDate = parseIsoDateOrNull(state.settings.lastBackupIso)
    val snoozedUntil = parseIsoDateOrNull(state.settings.backupReminderSnoozedUntilIso)
    val isSnoozed = snoozedUntil != null && hoje.isBefore(snoozedUntil)
    val daysSinceLastBackup = lastBackupDate?.let {
        ChronoUnit.DAYS.between(it, hoje).coerceAtLeast(0L)
    }

    val isOverdue = if (!hasUserData) {
        false
    } else if (lastBackupDate != null) {
        daysSinceLastBackup!! >= BACKUP_REMINDER_INTERVAL_DAYS
    } else {
        val txDates = state.transactions.mapNotNull { parseIsoDateOrNull(it.dataIso) }
        val ledgerDates = state.goalLedger.mapNotNull { parseIsoDateOrNull(it.dataIso) }
        val earliest = (txDates + ledgerDates)
            .filter { !it.isAfter(hoje) }
            .minOrNull()
        earliest != null && ChronoUnit.DAYS.between(earliest, hoje) >= BACKUP_REMINDER_INTERVAL_DAYS
    }

    return BackupReminderStatus(
        shouldShowBanner = hasUserData && !isSnoozed && isOverdue,
        lastBackupDate = lastBackupDate,
        daysSinceLastBackup = daysSinceLastBackup,
        isSnoozed = isSnoozed,
        snoozedUntil = snoozedUntil,
        hasUserData = hasUserData
    )
}

fun formatBackupDateBr(date: LocalDate): String =
    date.format(BACKUP_DATE_BR_FORMATTER)

fun formatBackupStatusSubtitle(status: BackupReminderStatus): String {
    val lastDate = status.lastBackupDate
        ?: return "Nenhum backup .json exportado ainda"
    return when (status.daysSinceLastBackup) {
        0L -> "Último backup hoje (${formatBackupDateBr(lastDate)})"
        1L -> "Último backup ontem (${formatBackupDateBr(lastDate)})"
        else -> "Último backup há ${status.daysSinceLastBackup} dias (${formatBackupDateBr(lastDate)})"
    }
}

fun formatBackupBannerTitle(status: BackupReminderStatus): String =
    if (status.lastBackupDate == null) {
        "Proteja seus dados com um backup"
    } else {
        "Faz ${status.daysSinceLastBackup} dias desde o último backup"
    }

fun formatBackupBannerBody(status: BackupReminderStatus): String =
    if (status.lastBackupDate == null) {
        "Seus dados ficam apenas neste aparelho. Salve uma cópia .json para evitar perdas."
    } else {
        "Seus dados ficam 100% offline neste aparelho. Exporte um arquivo .json atualizado para manter tudo seguro."
    }
