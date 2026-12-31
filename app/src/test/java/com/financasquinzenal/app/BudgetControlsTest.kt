package com.financasquinzenal.app

import com.financasquinzenal.app.domain.rules.STEP_CENTS
import com.financasquinzenal.app.domain.rules.crossesFloor
import com.financasquinzenal.app.domain.rules.sliderFraction
import com.financasquinzenal.app.domain.rules.snapToStep
import com.financasquinzenal.app.domain.rules.stepDown
import com.financasquinzenal.app.domain.rules.stepUp
import com.financasquinzenal.app.domain.rules.valueFromSlider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetControlsTest {

    @Test
    fun `snapToStep deve arredondar para o multiplo de passo mais proximo`() {
        assertEquals(1_000L, STEP_CENTS)
        assertEquals(1_000L, snapToStep(1_499L))
        assertEquals(2_000L, snapToStep(1_500L))
        assertEquals(0L, snapToStep(0L))
    }

    @Test
    fun `stepUp deve incrementar respeitando o saldo restante`() {
        assertEquals(46_000L, stepUp(currentCents = 45_000L, remainingCents = 1_500L))
        assertEquals(45_350L, stepUp(currentCents = 45_000L, remainingCents = 350L))
        assertEquals(45_000L, stepUp(currentCents = 45_000L, remainingCents = 0L))
        assertEquals(45_000L, stepUp(currentCents = 45_000L, remainingCents = -200L))
    }

    @Test
    fun `stepDown deve decrementar sem ficar negativo`() {
        assertEquals(44_000L, stepDown(currentCents = 45_000L))
        assertEquals(0L, stepDown(currentCents = 500L))
        assertEquals(0L, stepDown(currentCents = 0L))
    }

    @Test
    fun `valueFromSlider deve aplicar snap ao passo e limitar ao teto disponivel`() {
        assertEquals(
            47_000L,
            valueFromSlider(
                fraction = 0.5f,
                availableCents = 153_000L,
                currentCents = 45_000L,
                remainingCents = 2_000L
            )
        )
        assertEquals(
            15_000L,
            valueFromSlider(
                fraction = 0.1f,
                availableCents = 153_000L,
                currentCents = 45_000L,
                remainingCents = 2_000L
            )
        )
        assertEquals(
            0L,
            valueFromSlider(
                fraction = 0.0f,
                availableCents = 153_000L,
                currentCents = 45_000L,
                remainingCents = 2_000L
            )
        )
        assertEquals(
            45_000L,
            valueFromSlider(
                fraction = 1.0f,
                availableCents = 153_000L,
                currentCents = 45_000L,
                remainingCents = 0L
            )
        )
    }

    @Test
    fun `sliderFraction deve retornar fracao entre 0 e 1`() {
        assertEquals(0f, sliderFraction(plannedCents = 0L, availableCents = 0L), 0.0001f)
        assertEquals(0.294f, sliderFraction(plannedCents = 45_000L, availableCents = 153_000L), 0.001f)
        assertEquals(1f, sliderFraction(plannedCents = 200_000L, availableCents = 153_000L), 0.0001f)
    }

    @Test
    fun `crossesFloor deve detectar apenas a passagem de cima ou igual para abaixo do piso`() {
        assertTrue(crossesFloor(oldCents = 30_000L, newCents = 29_000L, floorCents = 30_000L))
        assertFalse(crossesFloor(oldCents = 29_000L, newCents = 28_000L, floorCents = 30_000L))
        assertFalse(crossesFloor(oldCents = 31_000L, newCents = 30_000L, floorCents = 30_000L))
        assertFalse(crossesFloor(oldCents = 30_000L, newCents = 29_000L, floorCents = null))
    }
}