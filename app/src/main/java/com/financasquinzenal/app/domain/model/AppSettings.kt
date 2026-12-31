package com.financasquinzenal.app.domain.model

import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.time.YearMonth

data class AppSettings(
    val salarioDia01: BigDecimal = MoneyUtil.ZERO,
    val salarioDia15: BigDecimal = MoneyUtil.ZERO,
    val tetoVariavel: BigDecimal = MoneyUtil.ZERO,
    val colchaoValor: BigDecimal = MoneyUtil.ZERO,
    val colchaoMeses: String = "",
    val ocultarSaldos: Boolean = false,
    val diaFechamentoCartao: Int = 8,
    val diaVencimentoCartao: Int = 15,
    val lembretesAtivos: Boolean = false,
    val lembreteHora: Int = 9,
    val lembreteMinuto: Int = 0,
    val lembreteDiasAntecedencia: Int = 1,
    val budgetAllocation: CategoryBudgetAllocation = CategoryBudgetAllocation(),
    val biometricLockEnabled: Boolean = false,
    val themeMode: String = "SISTEMA",
    val onboardingCompleted: Boolean = false,
    val mensalUnico: Boolean = false,
    val diaPagamentoUnico: Int = 1,
    val diaPagamentoQ1: Int = 1,
    val diaPagamentoQ2: Int = 15,
    val handledRolloverMonths: String = "",
    val lastBackupIso: String = "",
    val backupReminderSnoozedUntilIso: String = ""
) {
    val salarioPadraoMensal: BigDecimal
        get() = if (mensalUnico) salarioDia01 else salarioDia01 + salarioDia15

    val salarioPadraoMensalCents: Long
        get() = MoneyUtil.toCents(salarioPadraoMensal)

    fun isMesColchao(anoMes: YearMonth): Boolean {
        val alvo = anoMes.toString()
        return colchaoMeses.split(",")
            .map { it.trim() }
            .any { it == alvo }
    }

    fun isRolloverHandled(anoMes: YearMonth): Boolean {
        val alvo = anoMes.toString()
        return handledRolloverMonths.split(",")
            .map { it.trim() }
            .any { it == alvo }
    }
}
