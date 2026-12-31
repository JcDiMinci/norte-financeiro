package com.financasquinzenal.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.model.GoalProjection
import com.financasquinzenal.app.domain.rules.validarResgateMeta
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoalsAuditImprovementsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FinanceStore.resetForTests()
        context.deleteDatabase("financas_quinzenal_v2.db")
    }

    @After
    fun tearDown() {
        FinanceStore.resetForTests()
    }

    @Test
    fun `validarResgateMeta mascara valor maximo quando hideValues esta ligado`() {
        val errVisible = validarResgateMeta(
            valorResgate = BigDecimal("500.00"),
            saldoDisponivelResgate = BigDecimal("200.00"),
            hideValues = false
        )
        assertNotNull(errVisible)
        assertTrue(errVisible!!.contains("200,00"))

        val errHidden = validarResgateMeta(
            valorResgate = BigDecimal("500.00"),
            saldoDisponivelResgate = BigDecimal("200.00"),
            hideValues = true
        )
        assertNotNull(errHidden)
        assertFalse(errHidden!!.contains("200,00"))
        assertTrue(errHidden.contains("•"))
    }

    @Test
    fun `GoalProjection formatResumo diferencia acordo quitado de meta concluida`() {
        val proj = GoalProjection(
            goalId = "g1",
            guardado = BigDecimal("1000.00"),
            faltante = MoneyUtil.ZERO,
            ritmoMensalEstimado = MoneyUtil.ZERO,
            mesesRestantes = 0,
            dataEstimadaYm = YearMonth.of(2026, 12),
            isConcluida = true,
            baseadoEmHistorico = true
        )
        val hoje = LocalDate.of(2026, 12, 27)
        assertEquals("Meta concluída", proj.formatResumo(hoje = hoje, isDivida = false))
        assertEquals("Acordo quitado", proj.formatResumo(hoje = hoje, isDivida = true))
    }

    @Test
    fun `addGoalMovementReturning bloqueia resgate em divida e permite desfazer aporte`() = runBlocking {
        val store = FinanceStore.getInstance(context)
        store.awaitIdle(timeoutMs = 30_000L)

        val acordo = GoalItem(
            id = "div-1",
            nome = "Acordo Banco",
            metaValor = BigDecimal("2000.00"),
            isDivida = true
        )
        store.upsertGoal(acordo)
        store.awaitIdle(timeoutMs = 30_000L)

        val pagamento = store.addGoalMovementReturning(
            goalId = acordo.id,
            valorSigned = BigDecimal("500.00"),
            obs = "Parcela 1",
            dataIso = "2026-12-27"
        )
        assertNotNull(pagamento)
        store.awaitIdle(timeoutMs = 30_000L)

        // Resgate em dívida deve ser bloqueado mesmo com saldo positivo
        val resgateBloqueado = store.addGoalMovementReturning(
            goalId = acordo.id,
            valorSigned = BigDecimal("-100.00"),
            obs = "Tentativa",
            dataIso = "2026-12-27"
        )
        assertNull(resgateBloqueado)

        // Desfazer via deleteGoalMovement
        assertTrue(store.deleteGoalMovement(pagamento!!.id))
        store.awaitIdle(timeoutMs = 30_000L)
        assertTrue(store.state.value.goalLedger.none { it.id == pagamento.id })
    }
}
