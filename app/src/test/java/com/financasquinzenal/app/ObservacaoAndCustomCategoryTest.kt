package com.financasquinzenal.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.model.CustomCategory
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.BudgetEditorLogic
import com.financasquinzenal.app.domain.rules.calcularCategoriasRelatorio
import com.financasquinzenal.app.domain.rules.calcularOrcamentoMensal
import com.financasquinzenal.app.domain.rules.gerarParcelasCredito
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ObservacaoAndCustomCategoryTest {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private fun resetStoreSingleton() {
        FinanceStore.resetForTests()
    }

    private fun waitUntilLoaded(target: FinanceStore) {
        runBlocking { target.awaitLoaded(timeoutMs = 30_000L) }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        resetStoreSingleton()
        context.deleteDatabase(FinanceDbHelper.DATABASE_NAME)
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)
    }

    @After
    fun tearDown() {
        resetStoreSingleton()
    }

    @Test
    fun `observacao persiste em lancamentos parcelas e backup JSON`() {
        val single = TransactionItem(
            id = "tx-obs",
            tipo = TransactionType.EXPENSE,
            nome = "Mercado",
            valor = BigDecimal("180.00"),
            categoria = "Alimentação",
            dataIso = "2026-12-10",
            formaPagamento = "Pix",
            status = PaymentStatus.PAID_OR_RECEIVED,
            observacao = "Compras da semana no bairro"
        )
        val parcelas = gerarParcelasCredito(
            nome = "Ração",
            valorTotal = BigDecimal("200.00"),
            categoria = "Outros",
            dataCompra = LocalDate.of(2026, 12, 10),
            formaPagamento = "Crédito",
            primeiraParcelaStatus = PaymentStatus.PENDING,
            primeiraFatura = YearMonth.of(2026, 12),
            faturaDia = 15,
            totalParcelas = 2,
            observacao = "Saco 15kg"
        )
        store.upsertTransaction(single)
        store.upsertTransactionsBatch(parcelas)
        runBlocking { store.awaitIdle() }

        resetStoreSingleton()
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)

        val loadedSingle = store.state.value.transactions.first { it.id == "tx-obs" }
        assertEquals("Compras da semana no bairro", loadedSingle.observacao)
        assertTrue(store.state.value.transactions.filter { it.nome.startsWith("Ração") }.all { it.observacao == "Saco 15kg" })

        val exported = store.exportBackupJson()
        assertTrue(store.restoreBackupJson(exported))
        assertEquals("Compras da semana no bairro", store.state.value.transactions.first { it.id == "tx-obs" }.observacao)
    }

    @Test
    fun `categoria personalizada integra catalogo orcamento e relatorios`() {
        val pets = CustomCategory(id = "cat-pets", nome = "Pets", layer = CategoryLayer.ESSENTIAL, iconKey = CategoryKey.SAUDE)
        assertTrue(store.upsertCustomCategory(pets))
        assertTrue(CategoryCatalog.expenseCategories.contains("Pets"))
        assertEquals(CategoryLayer.ESSENTIAL, CategoryCatalog.layerOf("Pets"))
        assertEquals(CategoryKey.SAUDE, CategoryCatalog.categoryKeyOf("Pets"))

        val draft = BudgetEditorLogic.setPlanned(
            BudgetEditorLogic.fromAllocation(store.state.value.settings.budgetAllocation),
            "Pets",
            30_000L
        ).draft
        assertTrue(BudgetEditorLogic.visibleCategories(draft, CategoryLayer.ESSENTIAL, emptySet()).contains("Pets"))
        val allocation = BudgetEditorLogic.toAllocation(draft)
        store.updateBudgetAllocation(allocation)

        val txPets = TransactionItem(
            id = "tx-pet",
            tipo = TransactionType.EXPENSE,
            nome = "Veterinário",
            valor = BigDecimal("150.00"),
            categoria = "Pets",
            dataIso = "2026-12-12",
            formaPagamento = "Pix",
            status = PaymentStatus.PAID_OR_RECEIVED
        )
        store.upsertTransaction(txPets)
        runBlocking { store.awaitIdle() }

        val mes = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 15)
        val budget = calcularOrcamentoMensal(mes, store.state.value, listOf(txPets), hoje)
        val petsLine = budget.essentialLines.firstOrNull { it.key == "Pets" }
        assertEquals(30_000L, petsLine?.plannedCents)
        assertEquals(15_000L, petsLine?.spentCents)

        val reportRows = calcularCategoriasRelatorio(mes, store.state.value, listOf(txPets), hoje)
        val petsRow = reportRows.firstOrNull { it.category == "Pets" }
        assertEquals(CategoryKey.SAUDE, petsRow?.categoryKey)
        assertEquals(BigDecimal("150.00"), petsRow?.totalAmount)
    }

    @Test
    fun `rejeita duplicada ou nome padrao e migra ao renomear ou excluir`() {
        assertFalse(store.upsertCustomCategory(CustomCategory("c-dup", "Alimentação", CategoryLayer.ESSENTIAL, CategoryKey.ALIMENTACAO)))

        val viagem = CustomCategory("c-viagem", "Viagem", CategoryLayer.FLEXIBLE, CategoryKey.TRANSPORTE)
        assertTrue(store.upsertCustomCategory(viagem))
        assertFalse(store.upsertCustomCategory(CustomCategory("c-viagem-2", "viagem", CategoryLayer.FLEXIBLE, CategoryKey.LAZER)))

        store.upsertTransaction(
            TransactionItem("tx-v", TransactionType.EXPENSE, "Passagem", BigDecimal("400.00"), "Viagem", "2026-12-10", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )
        store.upsertFixedBill(
            FixedBill("fb-v", "Seguro viagem", "Viagem", BigDecimal("50.00"), 10, "Pix", "2026-12")
        )
        val alloc = BudgetEditorLogic.toAllocation(
            BudgetEditorLogic.setPlanned(BudgetEditorLogic.fromAllocation(store.state.value.settings.budgetAllocation), "Viagem", 50_000L).draft
        )
        store.updateBudgetAllocation(alloc)
        runBlocking { store.awaitIdle() }

        // Renomeia Viagem -> Férias
        assertTrue(store.upsertCustomCategory(viagem.copy(nome = "Férias")))
        runBlocking { store.awaitIdle() }
        assertEquals("Férias", store.state.value.transactions.first { it.id == "tx-v" }.categoria)
        assertEquals("Férias", store.state.value.fixedBills.first { it.id == "fb-v" }.categoria)
        assertEquals(50_000L, store.state.value.settings.budgetAllocation.plannedCentsFor("Férias"))

        // Exclui Férias -> move para Outros e limpa orçamento
        assertTrue(store.deleteCustomCategory("c-viagem"))
        runBlocking { store.awaitIdle() }
        resetStoreSingleton()
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)

        assertTrue(store.state.value.customCategories.isEmpty())
        assertEquals("Outros", store.state.value.transactions.first { it.id == "tx-v" }.categoria)
        assertEquals("Outros", store.state.value.fixedBills.first { it.id == "fb-v" }.categoria)
        assertEquals(0L, store.state.value.settings.budgetAllocation.plannedCentsFor("Férias"))
    }

    @Test
    fun `backup JSON preserva customCategories e orcamento alocado nelas`() {
        val pets = CustomCategory("cat-pets", "Pets", CategoryLayer.ESSENTIAL, CategoryKey.SAUDE)
        assertTrue(store.upsertCustomCategory(pets))
        val alloc = BudgetEditorLogic.toAllocation(
            BudgetEditorLogic.setPlanned(BudgetEditorLogic.fromAllocation(store.state.value.settings.budgetAllocation), "Pets", 25_000L).draft
        )
        store.updateBudgetAllocation(alloc)
        store.upsertTransaction(
            TransactionItem("tx-p", TransactionType.EXPENSE, "Banho", BigDecimal("70.00"), "Pets", "2026-12-08", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )
        runBlocking { store.awaitIdle() }

        val exported = store.exportBackupJson()

        // Restaura backup legado vazio (limpa customCategories)
        val legacy = """{"fixedBills":[],"paidFixedKeys":[],"transactions":[],"goals":[],"goalLedger":[],"settings":{"salarioDia01Cents":0,"salarioDia15Cents":0,"tetoVariavelCents":0,"colchaoValorCents":0}}"""
        assertTrue(store.restoreBackupJson(legacy))
        assertTrue(store.state.value.customCategories.isEmpty())

        // Restaura backup com Pets: deve preservar categoria, transação e valor no orçamento!
        assertTrue(store.restoreBackupJson(exported))
        assertEquals(1, store.state.value.customCategories.size)
        assertEquals("Pets", store.state.value.customCategories.first().nome)
        assertEquals("Pets", store.state.value.transactions.first { it.id == "tx-p" }.categoria)
        assertEquals(25_000L, store.state.value.settings.budgetAllocation.plannedCentsFor("Pets"))
    }
}
