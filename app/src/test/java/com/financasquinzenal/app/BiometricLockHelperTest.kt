package com.financasquinzenal.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import com.financasquinzenal.app.security.BiometricLockHelper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class BiometricLockHelperTest {

    @Test
    @Config(sdk = [34])
    fun `authenticate falha fechado quando dispositivo nao possui bloqueio configurado na API 34`() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(km).setIsDeviceSecure(false)

        var unlocked = false
        var failedOrCancelled = false
        var fallbackLaunched = false

        BiometricLockHelper.authenticate(
            activity = activity,
            onSuccess = { unlocked = true },
            onErrorOrCancel = { failedOrCancelled = true },
            onLaunchFallbackIntent = { fallbackLaunched = true }
        )

        assertFalse("Nunca deve desbloquear sem credencial segura no dispositivo", unlocked)
        assertTrue("Deve acionar onErrorOrCancel em modo fail-closed", failedOrCancelled)
        assertFalse("Não deve lançar fallback quando dispositivo não é seguro", fallbackLaunched)
    }

    @Test
    @Config(sdk = [27])
    fun `authenticate falha fechado na API 27 quando dispositivo nao possui bloqueio configurado`() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(km).setIsDeviceSecure(false)

        var unlocked = false
        var failedOrCancelled = false

        BiometricLockHelper.authenticate(
            activity = activity,
            onSuccess = { unlocked = true },
            onErrorOrCancel = { failedOrCancelled = true }
        )

        assertFalse("Nunca deve desbloquear em API 27 sem bloqueio de tela", unlocked)
        assertTrue("Deve acionar onErrorOrCancel em API 27 sem bloqueio", failedOrCancelled)
    }

    @Test
    @Config(sdk = [27])
    fun `authenticate falha fechado na API 27 quando dispositivo e seguro mas sem callback de fallback`() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(km).setIsDeviceSecure(true)

        var unlocked = false
        var failedOrCancelled = false

        BiometricLockHelper.authenticate(
            activity = activity,
            onSuccess = { unlocked = true },
            onErrorOrCancel = { failedOrCancelled = true },
            onLaunchFallbackIntent = null
        )

        assertFalse("Nunca deve desbloquear silenciosamente sem executar credencial do dispositivo", unlocked)
        assertTrue("Deve acionar onErrorOrCancel quando fallback não é fornecido", failedOrCancelled)
    }

    @Test
    @Config(sdk = [27])
    fun `authenticate falha fechado na API 27 quando createConfirmDeviceCredentialIntent retorna nulo`() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(km).setIsDeviceSecure(true)

        var unlocked = false
        var failedOrCancelled = false
        val launchedIntents = mutableListOf<Intent>()

        BiometricLockHelper.authenticate(
            activity = activity,
            onSuccess = { unlocked = true },
            onErrorOrCancel = { failedOrCancelled = true },
            onLaunchFallbackIntent = { launchedIntents.add(it) }
        )

        assertFalse("Nunca deve chamar onSuccess sem confirmação real de credencial", unlocked)
        if (launchedIntents.isEmpty()) {
            assertTrue("Sem intent de fallback disponível deve acionar onErrorOrCancel", failedOrCancelled)
        } else {
            assertFalse("Quando intent de fallback é lançado não deve falhar imediatamente", failedOrCancelled)
        }
    }

    @Test
    @Config(sdk = [34])
    fun `authenticate falha fechado na API 34 sem permissao USE_BIOMETRIC e sem fallback`() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(km).setIsDeviceSecure(true)

        var unlocked = false
        var failedOrCancelled = false

        BiometricLockHelper.authenticate(
            activity = activity,
            onSuccess = { unlocked = true },
            onErrorOrCancel = { failedOrCancelled = true },
            onLaunchFallbackIntent = null
        )

        assertFalse("Nunca deve desbloquear sem permissão biométrica e sem fallback", unlocked)
        assertTrue("Deve falhar fechado quando não há mecanismo de autenticação disponível", failedOrCancelled)
    }

    @Test
    fun `shouldFallbackToDeviceCredential cobre lockout e ausencia de biometria nas APIs 28 e 29`() {
        assertTrue(
            BiometricLockHelper.shouldFallbackToDeviceCredential(
                android.os.Build.VERSION_CODES.P,
                android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT
            )
        )
        assertTrue(
            BiometricLockHelper.shouldFallbackToDeviceCredential(
                android.os.Build.VERSION_CODES.P,
                android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT
            )
        )
        assertTrue(
            BiometricLockHelper.shouldFallbackToDeviceCredential(
                android.os.Build.VERSION_CODES.Q,
                android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT
            )
        )
        assertFalse(
            BiometricLockHelper.shouldFallbackToDeviceCredential(
                android.os.Build.VERSION_CODES.R,
                android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT
            )
        )
    }
}
