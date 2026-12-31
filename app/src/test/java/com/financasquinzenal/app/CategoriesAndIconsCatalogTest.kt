package com.financasquinzenal.app

import android.content.Context
import androidx.compose.ui.graphics.compositeOver
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.model.CustomCategory
import com.financasquinzenal.app.ui.components.categoryIcon
import com.financasquinzenal.app.ui.theme.BeatriceFinanceColors
import com.financasquinzenal.app.ui.theme.DarkFinanceColors
import com.financasquinzenal.app.ui.theme.FishmansFinanceColors
import com.financasquinzenal.app.ui.theme.LarksTonguesFinanceColors
import com.financasquinzenal.app.ui.theme.LightFinanceColors
import com.financasquinzenal.app.ui.theme.contrast
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CategoriesAndIconsCatalogTest {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    @Before
    fun setUp() {
        CategoryCatalog.setCustomCategories(emptyList())
        context = ApplicationProvider.getApplicationContext()
        FinanceStore.resetForTests()
        context.deleteDatabase(FinanceDbHelper.DATABASE_NAME)
        store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(timeoutMs = 30_000L) }
    }

    @After
    fun tearDown() {
        CategoryCatalog.setCustomCategories(emptyList())
        FinanceStore.resetForTests()
    }

    @Test
    fun `novas categorias padrao Trabalho Cafe Jogos e Academia estao configuradas corretamente`() {
        val esperadas = listOf("Trabalho", "Café", "Jogos", "Academia")
        esperadas.forEach { cat ->
            assertTrue("builtInExpenseCategories deve conter $cat", cat in CategoryCatalog.builtInExpenseCategories)
            assertTrue("builtInDisplayOrder deve conter $cat", cat in CategoryCatalog.builtInDisplayOrder)
            assertTrue("isBuiltInExpenseCategory($cat) deve ser true", CategoryCatalog.isBuiltInExpenseCategory(cat))
        }
        assertEquals(12, CategoryCatalog.builtInExpenseCategories.size)
        assertEquals(12, CategoryCatalog.builtInDisplayOrder.size)

        assertEquals("Trabalho", CategoryCatalog.normalizeCategory("trabalho"))
        assertEquals("Café", CategoryCatalog.normalizeCategory("cafeteria"))
        assertEquals("Jogos", CategoryCatalog.normalizeCategory("games"))
        assertEquals("Academia", CategoryCatalog.normalizeCategory("academia"))

        assertEquals(CategoryLayer.ESSENTIAL, CategoryCatalog.layerOf("Trabalho"))
        assertEquals(CategoryLayer.ESSENTIAL, CategoryCatalog.layerOf("Academia"))
        assertEquals(CategoryLayer.FLEXIBLE, CategoryCatalog.layerOf("Café"))
        assertEquals(CategoryLayer.FLEXIBLE, CategoryCatalog.layerOf("Jogos"))

        assertEquals(CategoryKey.TRABALHO, CategoryCatalog.categoryKeyOf("Trabalho"))
        assertEquals(CategoryKey.CAFE, CategoryCatalog.categoryKeyOf("Café"))
        assertEquals(CategoryKey.JOGOS, CategoryCatalog.categoryKeyOf("Jogos"))
        assertEquals(CategoryKey.ACADEMIA, CategoryCatalog.categoryKeyOf("Academia"))
    }

    @Test
    fun `suggestCategory classifica novas categorias preservando regras existentes`() {
        assertEquals("Café", CategoryCatalog.suggestCategory("Starbucks café"))
        assertEquals("Jogos", CategoryCatalog.suggestCategory("Steam jogos"))
        assertEquals("Academia", CategoryCatalog.suggestCategory("SmartFit academia"))
        assertEquals("Trabalho", CategoryCatalog.suggestCategory("Coworking escritório"))

        // Regressões importantes
        assertEquals("Transporte", CategoryCatalog.suggestCategory("Corrida Uber trabalho"))
        assertEquals("Alimentação", CategoryCatalog.suggestCategory("Ótima padaria"))
    }

    @Test
    fun `selectableCustomIconKeys possui 24 icones unicos e todos compilam vetores validos`() {
        val keys = CategoryCatalog.selectableCustomIconKeys
        assertEquals(24, keys.size)
        assertEquals(24, keys.distinct().size)

        keys.forEach { key ->
            val vec = categoryIcon(key)
            assertNotNull("Vetor para $key não pode ser nulo", vec)
            assertEquals(key, CategoryKey.fromCode(key.code))
        }
    }

    @Test
    fun `todos os 24 icones atingem contraste minimo no card e no badge nos 5 temas`() {
        val palettes = listOf(
            "Escuro" to DarkFinanceColors,
            "Claro" to LightFinanceColors,
            "Fishmans" to FishmansFinanceColors,
            "LarksTongues" to LarksTonguesFinanceColors,
            "Beatrice" to BeatriceFinanceColors
        )

        for ((themeName, palette) in palettes) {
            for (key in CategoryCatalog.selectableCustomIconKeys) {
                val tint = palette.categoryTint(key)
                val cardRatio = contrast(tint, palette.card)
                assertTrue(
                    String.format(Locale.US, "[%s] %s contraste no card = %.2f (< 3.0)", themeName, key.code, cardRatio),
                    cardRatio >= 3.0
                )
                val badgeBg = tint.copy(alpha = palette.categoryTintAlpha).compositeOver(palette.card)
                val badgeRatio = contrast(tint, badgeBg)
                assertTrue(
                    String.format(Locale.US, "[%s] %s contraste no badge = %.2f (< 3.0)", themeName, key.code, badgeRatio),
                    badgeRatio >= 3.0
                )
            }
        }
    }

    @Test
    fun `round trip SQLite e backup JSON preserva categorias personalizadas com novos icones`() {
        val pets = CustomCategory(
            id = "cat-pet",
            nome = "Pets",
            layer = CategoryLayer.ESSENTIAL,
            iconKey = CategoryKey.PET
        )
        val carro = CustomCategory(
            id = "cat-carro",
            nome = "Carro",
            layer = CategoryLayer.ESSENTIAL,
            iconKey = CategoryKey.VEICULO
        )

        assertTrue(store.upsertCustomCategory(pets))
        assertTrue(store.upsertCustomCategory(carro))
        runBlocking { store.awaitIdle() }

        val json = store.exportBackupJson()

        FinanceStore.resetForTests()
        context.deleteDatabase(FinanceDbHelper.DATABASE_NAME)
        store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(timeoutMs = 30_000L) }

        assertTrue(store.restoreBackupJson(json))
        runBlocking { store.awaitIdle() }

        val restored = store.state.value.customCategories
        assertEquals(CategoryKey.PET, restored.first { it.id == "cat-pet" }.iconKey)
        assertEquals(CategoryKey.VEICULO, restored.first { it.id == "cat-carro" }.iconKey)
        assertEquals(CategoryKey.PET, CategoryCatalog.categoryKeyOf("Pets"))
        assertEquals(CategoryKey.VEICULO, CategoryCatalog.categoryKeyOf("Carro"))
    }
}
