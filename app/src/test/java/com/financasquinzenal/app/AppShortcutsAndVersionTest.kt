package com.financasquinzenal.app

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppShortcutsAndVersionTest {

    @Test
    fun `versao do app esta atualizada para 1_1_0 com versionCode 3`() {
        assertEquals(3, BuildConfig.VERSION_CODE)
        assertEquals("1.1.0", BuildConfig.VERSION_NAME)
    }

    @Test
    fun `isQuickLaunchIntent reconhece atalho nativo e widget mas ignora abertura comum`() {
        val shortcutIntent = Intent(MainActivity.ACTION_QUICK_LAUNCH)
        assertTrue(MainActivity.isQuickLaunchIntent(shortcutIntent))

        val widgetIntent = Intent(Intent.ACTION_MAIN).apply {
            putExtra(FinanceWidgetProvider.EXTRA_OPEN_LAUNCH, true)
        }
        assertTrue(MainActivity.isQuickLaunchIntent(widgetIntent))

        val normalIntent = Intent(Intent.ACTION_MAIN)
        assertFalse(MainActivity.isQuickLaunchIntent(normalIntent))
        assertFalse(MainActivity.isQuickLaunchIntent(null))
    }
}
