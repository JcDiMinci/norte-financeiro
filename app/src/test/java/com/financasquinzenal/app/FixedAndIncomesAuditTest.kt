package com.financasquinzenal.app

import com.financasquinzenal.app.ui.screens.lancamentos.calculateLancamentosFilterMatches
import com.financasquinzenal.app.ui.screens.lancamentos.formatYearMonthBr
import com.financasquinzenal.app.ui.screens.lancamentos.parseAndNormalizeYearMonthInput
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FixedAndIncomesAuditTest {

    @Test
    fun `calculateLancamentosFilterMatches inclui receitas recorrentes e fixas no credito sem dupla contagem`() {
        // Aba Receitas: só uma receita recorrente encontrada
        assertEquals(
            1,
            calculateLancamentosFilterMatches(
                showFixas = false,
                showDiarias = false,
                showCredito = false,
                showReceitas = true,
                filteredFixedBillsCount = 0,
                filteredDespesasVarCount = 0,
                scopedFilteredCreditoCount = 0,
                scopedFilteredCreditFixedCount = 0,
                filteredReceitasCount = 0,
                filteredFixedIncomesCount = 1
            )
        )

        // Aba Crédito: soma compras do cartão filtrado + contas fixas do cartão filtrado
        assertEquals(
            3,
            calculateLancamentosFilterMatches(
                showFixas = false,
                showDiarias = false,
                showCredito = true,
                showReceitas = false,
                filteredFixedBillsCount = 5,
                filteredDespesasVarCount = 4,
                scopedFilteredCreditoCount = 2,
                scopedFilteredCreditFixedCount = 1,
                filteredReceitasCount = 3,
                filteredFixedIncomesCount = 2
            )
        )

        // Aba Todos: soma Fixas + Diárias + Receitas + Receitas recorrentes sem duplicar Crédito
        assertEquals(
            11,
            calculateLancamentosFilterMatches(
                showFixas = true,
                showDiarias = true,
                showCredito = true,
                showReceitas = true,
                filteredFixedBillsCount = 2,
                filteredDespesasVarCount = 4,
                scopedFilteredCreditoCount = 3,
                scopedFilteredCreditFixedCount = 1,
                filteredReceitasCount = 3,
                filteredFixedIncomesCount = 2
            )
        )
    }

    @Test
    fun `formatYearMonthBr e parseAndNormalizeYearMonthInput fazem roundtrip correto`() {
        assertEquals("12/2026", formatYearMonthBr("2026-12"))
        assertEquals("12/2026", formatYearMonthBr(YearMonth.of(2026, 12)))
        assertEquals("2026-12", parseAndNormalizeYearMonthInput("12/2026"))

        assertEquals("2027-05", parseAndNormalizeYearMonthInput("5/2027"))
        assertEquals("05/2027", formatYearMonthBr("5/2027"))

        assertEquals("", parseAndNormalizeYearMonthInput(""))
        assertEquals("", formatYearMonthBr(""))
        assertNull(parseAndNormalizeYearMonthInput("13/2026"))
        assertNull(parseAndNormalizeYearMonthInput("abc"))
    }
}
