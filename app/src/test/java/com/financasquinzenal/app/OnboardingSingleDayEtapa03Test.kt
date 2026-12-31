package com.financasquinzenal.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.TransactionType
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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
class OnboardingSingleDayEtapa03Test {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private fun closeCurrentStore() {
        if (::store.isInitialized) {
            runCatching {
                val scopeField = FinanceStore::class.java.getDeclaredField("ioScope").apply { isAccessible = true }
                val scope = scopeField.get(store) as CoroutineScope
                val job = scope.coroutineContext[Job]!!
                runBlocking {
                    withTimeoutOrNull(15_000L) {
                        job.children.toList().joinAll()
                    }
                }
                scope.cancel()
            }
            runCatching {
                val helperField = FinanceStore::class.java.getDeclaredField("helper").apply { isAccessible = true }
                (helperField.get(store) as FinanceDbHelper).close()
            }
        }
        val instanceField = FinanceStore::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }
        instanceField.set(null, null)
    }

    private fun resetStore() {
        closeCurrentStore()
        context.deleteDatabase("financas_quinzenal_v2.db")
    }

    private fun reopenStoreKeepingDatabase(): FinanceStore {
        closeCurrentStore()
        val reopened = FinanceStore.getInstance(context)
        store = reopened
        runBlocking { reopened.awaitLoaded(30_000L) }
        return reopened
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        resetStore()
        store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }
    }

    @After
    fun tearDown() {
        resetStore()
    }

    @Test
    fun `FIN-11 completeOnboarding respeita diaPagamentoUnico no modo mensal unico`() {
        val hoje = LocalDate.now()
        val ymHoje = YearMonth.from(hoje)
        val diaEscolhido = 5

        store.completeOnboarding(
            newSettings = AppSettings(
                salarioDia01 = BigDecimal("4200.00"),
                salarioDia15 = BigDecimal.ZERO,
                mensalUnico = true
            ),
            bills = emptyList(),
            goalsWithInitialSaved = emptyList(),
            lancarSalarioMesAtual = true,
            diaPagamentoUnico = diaEscolhido
        )

        val salarios = store.state.value.transactions.filter { it.tipo == TransactionType.INCOME }
        assertEquals(1, salarios.size)
        assertEquals(ymHoje.atDay(diaEscolhido).toString(), salarios.first().dataIso)
        assertEquals("Salário", salarios.first().categoria)
        assertEquals(BigDecimal("4200.00"), salarios.first().valor)
    }

    @Test
    fun `completeOnboarding sincroniza fechamento vencimento e nome do cartao principal em memoria e no SQLite`() {
        store.completeOnboarding(
            newSettings = AppSettings(
                salarioDia01 = BigDecimal("3500.00"),
                mensalUnico = true,
                diaFechamentoCartao = 20,
                diaVencimentoCartao = 27
            ),
            bills = emptyList(),
            goalsWithInitialSaved = emptyList(),
            lancarSalarioMesAtual = false,
            diaPagamentoUnico = 5,
            defaultCardName = "  Nubank  "
        )

        val inMemoryCards = store.state.value.creditCards
        assertEquals(1, inMemoryCards.size)
        val inMemoryCard = inMemoryCards.first()
        assertEquals("Nubank", inMemoryCard.nome)
        assertEquals(20, inMemoryCard.diaFechamento)
        assertEquals(27, inMemoryCard.diaVencimento)
        assertTrue(inMemoryCard.isDefault)

        val reopened = reopenStoreKeepingDatabase()
        val persistedCards = reopened.state.value.creditCards
        assertEquals(1, persistedCards.size)
        val persistedCard = persistedCards.first()
        assertEquals("Nubank", persistedCard.nome)
        assertEquals(20, persistedCard.diaFechamento)
        assertEquals(27, persistedCard.diaVencimento)
        assertTrue(persistedCard.isDefault)
        assertEquals(20, reopened.state.value.settings.diaFechamentoCartao)
        assertEquals(27, reopened.state.value.settings.diaVencimentoCartao)
    }

    @Test
    fun `completeOnboarding com defaultCardName vazio preserva Cartao Principal e atualiza datas`() {
        store.completeOnboarding(
            newSettings = AppSettings(
                salarioDia01 = BigDecimal("2800.00"),
                mensalUnico = true,
                diaFechamentoCartao = 5,
                diaVencimentoCartao = 12
            ),
            bills = emptyList(),
            goalsWithInitialSaved = emptyList(),
            lancarSalarioMesAtual = false,
            diaPagamentoUnico = 1,
            defaultCardName = "   "
        )

        val card = store.state.value.creditCards.first()
        assertEquals("Cartão Principal", card.nome)
        assertEquals(5, card.diaFechamento)
        assertEquals(12, card.diaVencimento)
        assertTrue(card.isDefault)
    }

    @Test
    fun `completeOnboarding sanitiza datas do cartao principal fora do intervalo 1 a 31`() {
        store.completeOnboarding(
            newSettings = AppSettings(
                salarioDia01 = BigDecimal("3000.00"),
                mensalUnico = true,
                diaFechamentoCartao = 0,
                diaVencimentoCartao = 45
            ),
            bills = emptyList(),
            goalsWithInitialSaved = emptyList(),
            lancarSalarioMesAtual = false,
            diaPagamentoUnico = 1,
            defaultCardName = "Inter"
        )

        val card = store.state.value.creditCards.first()
        assertEquals("Inter", card.nome)
        assertEquals(1, card.diaFechamento)
        assertEquals(31, card.diaVencimento)
        assertEquals(1, store.state.value.settings.diaFechamentoCartao)
        assertEquals(31, store.state.value.settings.diaVencimentoCartao)
    }

    @Test
    fun `isValidDayOfMonth aceita 1 a 31 e rejeita valores invalidos`() {
        assertTrue(isValidDayOfMonth("1"))
        assertTrue(isValidDayOfMonth("15"))
        assertTrue(isValidDayOfMonth("31"))
        assertFalse(isValidDayOfMonth(""))
        assertFalse(isValidDayOfMonth("0"))
        assertFalse(isValidDayOfMonth("32"))
        assertFalse(isValidDayOfMonth("abc"))
    }

    @Test
    fun `validateOnboardingFixedBill exige dia para Pix e dispensa dia manual no Credito`() {
        assertNotNull(validateOnboardingFixedBill("", 1000L, "10", "Pix"))
        assertNotNull(validateOnboardingFixedBill("Aluguel", 0L, "10", "Pix"))
        assertNotNull(validateOnboardingFixedBill("Aluguel", 150000L, "0", "Pix"))
        assertNotNull(validateOnboardingFixedBill("Aluguel", 150000L, "32", "Pix"))
        assertNotNull(validateOnboardingFixedBill("Aluguel", 150000L, "", "Pix"))
        assertNull(validateOnboardingFixedBill("Aluguel", 150000L, "10", "Pix"))

        assertNull(validateOnboardingFixedBill("Streaming", 3990L, "", "Crédito"))
        assertNull(validateOnboardingFixedBill("Streaming", 3990L, "99", "Crédito"))
        assertNotNull(validateOnboardingFixedBill("Streaming", 0L, "10", "Crédito"))
    }

    @Test
    fun `validateOnboardingGoalAmounts bloqueia saldo inicial maior que alvo`() {
        assertNotNull(validateOnboardingGoalAmounts("", 100000L, 0L, false))
        assertNotNull(validateOnboardingGoalAmounts("Viagem", 0L, 0L, false))
        assertNotNull(validateOnboardingGoalAmounts("Viagem", 100000L, 100001L, false))
        assertNotNull(validateOnboardingGoalAmounts("Acordo", 50000L, 60000L, true))
        assertEquals(
            "O valor já guardado não pode ser maior que o valor alvo.",
            validateOnboardingGoalAmounts("Viagem", 100000L, 120000L, false)
        )
        assertEquals(
            "O valor já pago não pode ser maior que o total da dívida.",
            validateOnboardingGoalAmounts("Acordo", 50000L, 60000L, true)
        )
        assertNull(validateOnboardingGoalAmounts("Viagem", 100000L, 100000L, false))
        assertNull(validateOnboardingGoalAmounts("Reserva", 500000L, 150000L, false))
        assertNull(validateOnboardingGoalAmounts("Acordo", 50000L, 0L, true))
    }
}
