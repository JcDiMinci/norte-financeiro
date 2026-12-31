package com.financasquinzenal.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.widget.RemoteViews
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.rules.calcularPlanoOrcamentoQuinzenal
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Widget nativo da tela inicial exibindo o saldo previsto do mês atual,
 * o saldo livre para gastos diários e atalho direto "+ Lançar".
 */
class FinanceWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                val appCtx = context.applicationContext
                val manager = AppWidgetManager.getInstance(appCtx)
                val ids = manager.getAppWidgetIds(ComponentName(appCtx, FinanceWidgetProvider::class.java))
                if (ids != null && ids.isNotEmpty()) {
                    onUpdate(appCtx, manager, ids)
                }
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val appCtx = context.applicationContext
        val store = FinanceStore.getInstance(appCtx)
        if (!store.state.value.isLoading) {
            for (appWidgetId in appWidgetIds) {
                updateSingleWidget(appCtx, appWidgetManager, appWidgetId)
            }
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                store.awaitLoaded(timeoutMs = 4_000L)
                if (!store.state.value.isLoading) {
                    for (appWidgetId in appWidgetIds) {
                        updateSingleWidget(appCtx, appWidgetManager, appWidgetId)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal data class WidgetBalanceDisplay(
        val label: String,
        val formattedValue: String,
        val isDeficitHighlight: Boolean
    )

    companion object {
        const val EXTRA_OPEN_LAUNCH = "open_quick_launch"

        private val COLOR_LABEL_NORMAL_DARK = Color.parseColor("#9BB0C9")
        private val COLOR_LABEL_DEFICIT_DARK = Color.parseColor("#FF8AA0")
        private val COLOR_VALUE_NORMAL_DARK = Color.parseColor("#ECF3FC")
        private val COLOR_VALUE_DEFICIT_DARK = Color.parseColor("#FF8AA0")
        private val COLOR_DAILY_OK_DARK = Color.parseColor("#6EE7B7")
        private val COLOR_DAILY_WARNING_DARK = Color.parseColor("#F6C75A")
        private val COLOR_BTN_TEXT_DARK = Color.parseColor("#062946")

        private val COLOR_LABEL_NORMAL_LIGHT = Color.parseColor("#52635A")
        private val COLOR_LABEL_DEFICIT_LIGHT = Color.parseColor("#C0262D")
        private val COLOR_VALUE_NORMAL_LIGHT = Color.parseColor("#0F1A14")
        private val COLOR_VALUE_DEFICIT_LIGHT = Color.parseColor("#C0262D")
        private val COLOR_DAILY_OK_LIGHT = Color.parseColor("#0E7A45")
        private val COLOR_DAILY_WARNING_LIGHT = Color.parseColor("#A94E00")
        private val COLOR_BTN_TEXT_LIGHT = Color.parseColor("#FFFFFF")

        internal fun shouldHideWidgetBalances(settings: AppSettings): Boolean =
            settings.ocultarSaldos || settings.biometricLockEnabled

        /**
         * Formata rótulo, valor e destaque de déficit para o Widget (UI-06).
         * Quando [ocultar] está ativo, nunca vaza estado de déficit por texto nem cor.
         */
        internal data class WidgetDailyDisplay(
            val formattedValue: String,
            val isExhausted: Boolean
        )

        internal fun buildWidgetDailyDisplay(
            livreAmount: BigDecimal,
            activeLimit: BigDecimal,
            ocultar: Boolean
        ): WidgetDailyDisplay {
            if (ocultar) {
                return WidgetDailyDisplay(
                    formattedValue = MoneyUtil.formatBrl(livreAmount, true),
                    isExhausted = false
                )
            }
            if (activeLimit <= MoneyUtil.ZERO) {
                return WidgetDailyDisplay(
                    formattedValue = "Sem teto",
                    isExhausted = false
                )
            }
            return WidgetDailyDisplay(
                formattedValue = MoneyUtil.formatBrl(livreAmount, false),
                isExhausted = livreAmount <= MoneyUtil.ZERO
            )
        }

        internal fun buildWidgetBalanceDisplay(
            saldoPrevisto: BigDecimal,
            ocultar: Boolean
        ): WidgetBalanceDisplay {
            val isDeficit = !ocultar && saldoPrevisto < MoneyUtil.ZERO
            return WidgetBalanceDisplay(
                label = if (isDeficit) "Déficit previsto" else "Saldo previsto",
                formattedValue = MoneyUtil.formatBrl(saldoPrevisto, ocultar),
                isDeficitHighlight = isDeficit
            )
        }

        fun updateAllWidgets(context: Context) {
            val appCtx = context.applicationContext
            val store = FinanceStore.getInstance(appCtx)
            if (store.state.value.isLoading) return
            val manager = AppWidgetManager.getInstance(appCtx)
            val componentName = ComponentName(appCtx, FinanceWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(componentName)
            if (ids != null && ids.isNotEmpty()) {
                for (id in ids) {
                    updateSingleWidget(appCtx, manager, id)
                }
            }
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val store = FinanceStore.getInstance(context)
            val state = store.state.value
            if (state.isLoading) return
            val ocultar = shouldHideWidgetBalances(state.settings)
            val hoje = LocalDate.now()
            val ymAtual = YearMonth.from(hoje)
            val summary = calcularResumoMensal(
                mesAtual = ymAtual,
                state = state,
                hojeYm = ymAtual
            )
            val quinzenaPlan = if (!state.settings.mensalUnico) {
                calcularPlanoOrcamentoQuinzenal(
                    mesAtual = ymAtual,
                    state = state,
                    hoje = hoje
                )
            } else null

            val activeQuinz = quinzenaPlan?.activeQuinzena
            val livreLabelText = if (activeQuinz != null) {
                "Livre ${activeQuinz.index}ª quinz."
            } else {
                context.getString(R.string.widget_daily_free)
            }
            val livreAmountToShow = if (activeQuinz != null) {
                activeQuinz.variableRemaining.max(MoneyUtil.ZERO)
            } else {
                summary.livreDiarias
            }
            val activeLimitToCheck = activeQuinz?.variableLimitEffective ?: summary.tetoDiarioAtivo

            val balanceUi = buildWidgetBalanceDisplay(summary.saldoPrevisto, ocultar)
            val dailyUi = buildWidgetDailyDisplay(livreAmountToShow, activeLimitToCheck, ocultar)

            val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val labelNormal = if (isNight) COLOR_LABEL_NORMAL_DARK else COLOR_LABEL_NORMAL_LIGHT
            val labelDeficit = if (isNight) COLOR_LABEL_DEFICIT_DARK else COLOR_LABEL_DEFICIT_LIGHT
            val valueNormal = if (isNight) COLOR_VALUE_NORMAL_DARK else COLOR_VALUE_NORMAL_LIGHT
            val valueDeficit = if (isNight) COLOR_VALUE_DEFICIT_DARK else COLOR_VALUE_DEFICIT_LIGHT
            val dailyOk = if (isNight) COLOR_DAILY_OK_DARK else COLOR_DAILY_OK_LIGHT
            val dailyWarn = if (isNight) COLOR_DAILY_WARNING_DARK else COLOR_DAILY_WARNING_LIGHT
            val btnText = if (isNight) COLOR_BTN_TEXT_DARK else COLOR_BTN_TEXT_LIGHT

            val views = RemoteViews(context.packageName, R.layout.widget_financas).apply {
                setTextViewText(R.id.widget_month_title, MoneyUtil.formatMesExtenso(ymAtual))
                setTextColor(R.id.widget_month_title, labelNormal)
                setTextColor(R.id.widget_btn_lancar, btnText)
                setTextViewText(R.id.widget_livre_label, livreLabelText)
                setTextColor(R.id.widget_livre_label, labelNormal)
                setTextViewText(R.id.widget_saldo_label, balanceUi.label)
                setTextColor(
                    R.id.widget_saldo_label,
                    if (balanceUi.isDeficitHighlight) labelDeficit else labelNormal
                )
                setTextViewText(R.id.widget_saldo_previsto, balanceUi.formattedValue)
                setTextColor(
                    R.id.widget_saldo_previsto,
                    if (balanceUi.isDeficitHighlight) valueDeficit else valueNormal
                )
                setTextViewText(R.id.widget_livre_diarias, dailyUi.formattedValue)
                setTextColor(
                    R.id.widget_livre_diarias,
                    if (dailyUi.isExhausted) dailyWarn else dailyOk
                )

                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openAppPending = PendingIntent.getActivity(
                    context,
                    5501,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.widget_root, openAppPending)

                val quickLaunchIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_OPEN_LAUNCH, true)
                }
                val quickLaunchPending = PendingIntent.getActivity(
                    context,
                    5502,
                    quickLaunchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.widget_btn_lancar, quickLaunchPending)
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
