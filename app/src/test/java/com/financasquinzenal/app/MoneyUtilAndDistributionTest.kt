package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.rules.calcularDistribuicaoMensal
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.time.YearMonth
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyUtilAndDistributionTest {

    private fun String.normalizeSpaces(): String = replace('\u00A0', ' ')

    @Test
    fun `deve converter entre Double, centimos e BigDecimal com escala de duas casas`() {
        assertEquals(BigDecimal("123.46"), MoneyUtil.bd(123.455))
        assertEquals(BigDecimal("4500.90"), MoneyUtil.fromCents(450090L))
        assertEquals(450090L, MoneyUtil.toCents(BigDecimal("4500.90")))
    }

    @Test
    fun `toCents deve saturar sem overflow silencioso para valores extremos`() {
        assertEquals(Long.MAX_VALUE, MoneyUtil.toCents(BigDecimal("100000000000000000000.00")))
        assertEquals(Long.MIN_VALUE, MoneyUtil.toCents(BigDecimal("-100000000000000000000.00")))
        assertEquals(Long.MAX_VALUE, MoneyUtil.toCents(MoneyUtil.fromCents(Long.MAX_VALUE)))
        assertEquals(Long.MIN_VALUE, MoneyUtil.toCents(MoneyUtil.fromCents(Long.MIN_VALUE)))
    }

    @Test
    fun `deve interpretar entradas monetarias em pt-BR incluindo milhares e rejeitar textos invalidos`() {
        assertEquals(BigDecimal("1234.56"), MoneyUtil.parseInput("R$ 1.234,56"))
        assertEquals(BigDecimal("1234.56"), MoneyUtil.parseInput("1,234.56"))
        assertEquals(BigDecimal("89.90"), MoneyUtil.parseInput("89,90"))
        assertEquals(BigDecimal("50.00"), MoneyUtil.parseInput("50"))
        assertEquals(BigDecimal("1500.00"), MoneyUtil.parseInput("1.500"))
        assertEquals(BigDecimal("1500.00"), MoneyUtil.parseInput("R$ 1.500"))
        assertEquals(BigDecimal("1234567.00"), MoneyUtil.parseInput("1.234.567"))
        assertEquals(BigDecimal("-2500.00"), MoneyUtil.parseInput("-2.500"))
        assertEquals(BigDecimal("0.50"), MoneyUtil.parseInput("0.500"))
        assertEquals(BigDecimal("1.50"), MoneyUtil.parseInput("1.50"))
        assertEquals(BigDecimal("1234.56"), MoneyUtil.parseInput("1234.56"))
        assertNull(MoneyUtil.parseInput("1.2.3"))
        assertNull(MoneyUtil.parseInput(""))
        assertNull(MoneyUtil.parseInput("   "))
        assertNull(MoneyUtil.parseInput("abc"))
        // MLH-02: rejeitar notacao cientifica, agrupamento invalido e valores astronomicos
        assertNull(MoneyUtil.parseInput("1e9999999"))
        assertNull(MoneyUtil.parseInput("1E6"))
        assertNull(MoneyUtil.parseInput("10.50,00"))
        assertNull(MoneyUtil.parseInput("1,23.45"))
        assertNull(MoneyUtil.parseInput("1,234,56"))
        assertNull(MoneyUtil.parseInput("99999999999999999999"))
    }

    @Test
    fun `deve formatar moeda BRL, centavos e aplicar mascara quando ocultar estiver ativo`() {
        assertEquals("R$ 1.500,50", MoneyUtil.formatBrl(BigDecimal("1500.50")).normalizeSpaces())
        assertEquals("R$ 1.500,50", MoneyUtil.formatBrlCents(150_050L).normalizeSpaces())
        assertEquals("-R$ 500,00", MoneyUtil.formatBrlCents(-50_000L).normalizeSpaces())
        assertEquals("R$ ••••", MoneyUtil.formatBrl(BigDecimal("1500.50"), ocultar = true))
        assertEquals("R$ ••••", MoneyUtil.formatBrlCents(150_050L, ocultar = true))
        assertEquals("1.500,50", MoneyUtil.formatNumericOnly(BigDecimal("1500.50")).normalizeSpaces())
        assertEquals("1.500,50", MoneyUtil.formatNumericCents(150_050L).normalizeSpaces())
        assertEquals("••••", MoneyUtil.formatNumericOnly(BigDecimal("1500.50"), ocultar = true))
    }

    @Test
    fun `formatBrl e formatNumericOnly devem ser seguros sob chamadas concorrentes`() {
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = (0 until 8).map { threadIdx ->
                Callable {
                    repeat(200) { iter ->
                        val cents = ((threadIdx + 1) * 100_000L) + iter
                        val expectedNum = MoneyUtil.fromCents(cents)
                        val brl = MoneyUtil.formatBrl(expectedNum).normalizeSpaces()
                        val num = MoneyUtil.formatNumericOnly(expectedNum).normalizeSpaces()
                        assertEquals("R$ $num", brl)
                    }
                }
            }
            pool.invokeAll(tasks).forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `deve calcular distribuicao quinzenal com divisao exata de centimos impares`() {
        val ym = YearMonth.of(2026, 12)
        val settings = AppSettings(
            salarioDia01 = BigDecimal("2000.00"),
            salarioDia15 = BigDecimal("2000.01"),
            tetoVariavel = BigDecimal("1200.00"),
            colchaoValor = BigDecimal("500.00"),
            colchaoMeses = "2026-12, 2027-01",
            mensalUnico = false
        )

        val dist = calcularDistribuicaoMensal(
            anoMes = ym,
            rendaTotal = BigDecimal("4000.01"),
            contasFixas = BigDecimal("1300.00"),
            settings = settings
        )

        // Sobra para aporte: 4000.01 - 1300.00 - 1200.00 - 500.00 = 1000.01
        assertEquals(BigDecimal("1300.00"), dist.contasFixas)
        assertEquals(BigDecimal("1200.00"), dist.orcamentoVariavel)
        assertEquals(BigDecimal("500.00"), dist.colchaoPosFerias)
        assertEquals(BigDecimal("1000.01"), dist.aportePrincipal)
        assertEquals(BigDecimal("500.01"), dist.sugestaoDia01)
        assertEquals(BigDecimal("500.00"), dist.sugestaoDia15)
    }

    @Test
    fun `deve concentrar 100 por cento do aporte no dia 01 quando mensalUnico estiver ativo`() {
        val ym = YearMonth.of(2026, 12)
        val settings = AppSettings(
            salarioDia01 = BigDecimal("3500.00"),
            tetoVariavel = BigDecimal("1000.00"),
            colchaoValor = BigDecimal("400.00"),
            colchaoMeses = "2027-02",
            mensalUnico = true
        )

        val dist = calcularDistribuicaoMensal(
            anoMes = ym,
            rendaTotal = BigDecimal("3500.00"),
            contasFixas = BigDecimal("1200.00"),
            settings = settings
        )

        assertEquals(BigDecimal("0.00"), dist.colchaoPosFerias)
        assertEquals(BigDecimal("1300.00"), dist.aportePrincipal)
        assertEquals(BigDecimal("1300.00"), dist.sugestaoDia01)
        assertEquals(BigDecimal("0.00"), dist.sugestaoDia15)
    }

    @Test
    fun `nao deve gerar valores negativos quando contas fixas superam a renda`() {
        val settings = AppSettings(
            tetoVariavel = BigDecimal("800.00"),
            colchaoValor = BigDecimal("300.00"),
            colchaoMeses = "2026-12"
        )

        val dist = calcularDistribuicaoMensal(
            anoMes = YearMonth.of(2026, 12),
            rendaTotal = BigDecimal("1000.00"),
            contasFixas = BigDecimal("1500.00"),
            settings = settings
        )

        assertEquals(BigDecimal("0.00"), dist.orcamentoVariavel)
        assertEquals(BigDecimal("0.00"), dist.colchaoPosFerias)
        assertEquals(BigDecimal("0.00"), dist.aportePrincipal)
    }
}
