package com.financasquinzenal.app.domain.util

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

object MoneyUtil {
    val ZERO: BigDecimal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
    private val ptBr: Locale = Locale.forLanguageTag("pt-BR")
    private val MIN_LONG_BI: BigInteger = BigInteger.valueOf(Long.MIN_VALUE)
    private val MAX_LONG_BI: BigInteger = BigInteger.valueOf(Long.MAX_VALUE)
    private val MAX_PARSE_ABS_VALUE: BigDecimal = BigDecimal("999999999999.99")
    private val ALLOWED_CHARS_REGEX = Regex("^[+-]?[0-9.,]+$")
    private val PT_BR_MIXED_REGEX = Regex("^[+-]?\\d{1,3}(\\.\\d{3})+(,\\d+)?$")
    private val EN_US_MIXED_REGEX = Regex("^[+-]?\\d{1,3}(,\\d{3})+(\\.\\d+)?$")
    private val COMMA_DECIMAL_REGEX = Regex("^[+-]?\\d+(,\\d+)?$")
    private val DOT_DECIMAL_REGEX = Regex("^[+-]?\\d+(\\.\\d+)?$")
    private val PT_BR_THOUSANDS_REGEX = Regex("^[+-]?[1-9]\\d{0,2}(\\.\\d{3})+$")
    private val INTEGER_ONLY_REGEX = Regex("^[+-]?\\d+$")

    private val currencyFormat: ThreadLocal<NumberFormat> = ThreadLocal.withInitial {
        NumberFormat.getCurrencyInstance(ptBr)
    }

    private val numericFormat: ThreadLocal<NumberFormat> = ThreadLocal.withInitial {
        NumberFormat.getNumberInstance(ptBr).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }

    fun bd(valor: Double): BigDecimal =
        BigDecimal.valueOf(valor).setScale(2, RoundingMode.HALF_UP)

    fun fromCents(cents: Long): BigDecimal =
        BigDecimal.valueOf(cents, 2).setScale(2, RoundingMode.HALF_UP)

    fun toCents(valor: BigDecimal): Long {
        val scaled = valor.setScale(2, RoundingMode.HALF_UP).movePointRight(2).toBigIntegerExact()
        return when {
            scaled > MAX_LONG_BI -> Long.MAX_VALUE
            scaled < MIN_LONG_BI -> Long.MIN_VALUE
            else -> scaled.longValueExact()
        }
    }

    fun parseInput(texto: String): BigDecimal? {
        val limpo = texto.trim()
            .replace("R$", "", ignoreCase = true)
            .replace("\\s".toRegex(), "")
        if (limpo.isEmpty() || limpo.length > 32) return null
        if (!ALLOWED_CHARS_REGEX.matches(limpo)) return null

        val normalizado = when {
            limpo.contains(",") && limpo.contains(".") -> {
                if (limpo.lastIndexOf(',') > limpo.lastIndexOf('.')) {
                    if (!PT_BR_MIXED_REGEX.matches(limpo)) return null
                    limpo.replace(".", "").replace(",", ".")
                } else {
                    if (!EN_US_MIXED_REGEX.matches(limpo)) return null
                    limpo.replace(",", "")
                }
            }
            limpo.contains(",") -> {
                if (!COMMA_DECIMAL_REGEX.matches(limpo)) return null
                limpo.replace(",", ".")
            }
            limpo.contains(".") -> {
                if (PT_BR_THOUSANDS_REGEX.matches(limpo)) {
                    limpo.replace(".", "")
                } else {
                    if (!DOT_DECIMAL_REGEX.matches(limpo)) return null
                    limpo
                }
            }
            else -> {
                if (!INTEGER_ONLY_REGEX.matches(limpo)) return null
                limpo
            }
        }

        val parsed = normalizado.toBigDecimalOrNull() ?: return null
        if (parsed.abs() > MAX_PARSE_ABS_VALUE) return null
        return parsed.setScale(2, RoundingMode.HALF_UP)
    }

    fun formatBrl(valor: BigDecimal, ocultar: Boolean = false): String {
        if (ocultar) return "R$ ••••"
        return currencyFormat.get()!!.format(valor.setScale(2, RoundingMode.HALF_UP))
    }

    fun formatBrlCents(cents: Long, ocultar: Boolean = false): String =
        formatBrl(fromCents(cents), ocultar)

    fun formatNumericOnly(valor: BigDecimal, ocultar: Boolean = false): String {
        if (ocultar) return "••••"
        return numericFormat.get()!!.format(valor.setScale(2, RoundingMode.HALF_UP))
    }

    fun formatNumericCents(cents: Long, ocultar: Boolean = false): String =
        formatNumericOnly(fromCents(cents), ocultar)

    fun formatMesExtenso(ym: YearMonth): String {
        val mes = ym.month.getDisplayName(TextStyle.FULL, ptBr)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(ptBr) else it.toString() }
        return "$mes ${ym.year}"
    }
}

