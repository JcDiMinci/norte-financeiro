package com.financasquinzenal.app.security

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat

object BiometricLockHelper {
    fun isDeviceSecure(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km?.isDeviceSecure == true) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(BiometricManager::class.java)
            val canAuth = bm?.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) return true
        }
        return false
    }

    fun authenticate(
        activity: Activity,
        title: String = "Norte Financeiro",
        subtitle: String = "Confirme sua biometria, PIN ou senha para acessar",
        onSuccess: () -> Unit,
        onErrorOrCancel: () -> Unit = {},
        onLaunchFallbackIntent: ((Intent) -> Unit)? = null,
        onErrorMessage: ((String) -> Unit)? = null
    ): CancellationSignal? {
        if (!isDeviceSecure(activity)) {
            onErrorOrCancel()
            return null
        }

        fun tryDeviceCredentialFallback(): Boolean {
            if (onLaunchFallbackIntent == null) return false
            val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
            @Suppress("DEPRECATION")
            val fallbackIntent = km.createConfirmDeviceCredentialIntent(title, subtitle) ?: return false
            return runCatching {
                onLaunchFallbackIntent(fallbackIntent)
                true
            }.getOrDefault(false)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val hasBiometricPermission = ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.USE_BIOMETRIC
            ) == PackageManager.PERMISSION_GRANTED

            if (hasBiometricPermission) {
                val signal = CancellationSignal()
                val started = runCatching {
                    val executor = activity.mainExecutor
                    val callback = object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            super.onAuthenticationSucceeded(result)
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            super.onAuthenticationError(errorCode, errString)
                            if (shouldFallbackToDeviceCredential(Build.VERSION.SDK_INT, errorCode) &&
                                tryDeviceCredentialFallback()
                            ) {
                                return
                            }
                            if ((errorCode == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT ||
                                        errorCode == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT) &&
                                !errString.isNullOrBlank()
                            ) {
                                onErrorMessage?.invoke(errString.toString())
                            }
                            onErrorOrCancel()
                        }

                        override fun onAuthenticationFailed() {
                            super.onAuthenticationFailed()
                        }
                    }

                    val builder = BiometricPrompt.Builder(activity)
                        .setTitle(title)
                        .setSubtitle(subtitle)

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        builder.setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                        )
                    } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                        @Suppress("DEPRECATION")
                        builder.setDeviceCredentialAllowed(true)
                    } else {
                        val negLabel = if (onLaunchFallbackIntent != null) "Usar PIN ou senha" else "Cancelar"
                        builder.setNegativeButton(negLabel, executor) { _, _ ->
                            if (!tryDeviceCredentialFallback()) {
                                onErrorOrCancel()
                            }
                        }
                    }

                    builder.build().authenticate(signal, executor, callback)
                }.isSuccess

                if (started) return signal
            }
        }

        if (!tryDeviceCredentialFallback()) {
            onErrorOrCancel()
        }
        return null
    }

    internal fun shouldFallbackToDeviceCredential(sdkInt: Int, errorCode: Int): Boolean {
        if (sdkInt > Build.VERSION_CODES.Q) return false
        return errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT
    }
}