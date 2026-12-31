package com.financasquinzenal.app.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.DEFAULT_CREDIT_CARD_ID
import com.financasquinzenal.app.domain.util.MoneyUtil

class FinanceDbHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        runCatching { db.enableWriteAheadLogging() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE fixed_bills (
                id TEXT PRIMARY KEY,
                nome TEXT NOT NULL,
                categoria TEXT NOT NULL,
                valor_cents INTEGER NOT NULL CHECK(valor_cents >= 0),
                dia_vencimento INTEGER NOT NULL CHECK(dia_vencimento BETWEEN 1 AND 31),
                forma_pagamento TEXT NOT NULL,
                inicio_ym TEXT NOT NULL DEFAULT '',
                fim_ym TEXT NOT NULL DEFAULT '',
                card_id TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE fixed_bill_payments (
                payment_key TEXT PRIMARY KEY,
                bill_id TEXT NOT NULL REFERENCES fixed_bills(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE transactions (
                id TEXT PRIMARY KEY,
                tipo TEXT NOT NULL CHECK(tipo IN ('EXPENSE', 'INCOME')),
                nome TEXT NOT NULL,
                valor_cents INTEGER NOT NULL CHECK(valor_cents >= 0),
                categoria TEXT NOT NULL,
                data_iso TEXT NOT NULL,
                forma_pagamento TEXT NOT NULL,
                status TEXT NOT NULL CHECK(status IN ('PAID', 'PENDING')),
                fatura_ym TEXT NOT NULL DEFAULT '',
                fatura_dia INTEGER NOT NULL DEFAULT 0 CHECK(fatura_dia BETWEEN 0 AND 31),
                installment_group_id TEXT NOT NULL DEFAULT '',
                card_id TEXT NOT NULL DEFAULT '',
                observacao TEXT NOT NULL DEFAULT '',
                credit_entry_type TEXT NOT NULL DEFAULT 'PURCHASE',
                origin_invoice_ym TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE goals (
                id TEXT PRIMARY KEY,
                nome TEXT NOT NULL,
                meta_cents INTEGER NOT NULL CHECK(meta_cents >= 0),
                is_divida INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE goal_ledger (
                id TEXT PRIMARY KEY,
                goal_id TEXT NOT NULL REFERENCES goals(id) ON DELETE CASCADE,
                valor_cents INTEGER NOT NULL,
                data_iso TEXT NOT NULL,
                observacao TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE settings (
                id INTEGER PRIMARY KEY,
                salario_01_cents INTEGER NOT NULL,
                salario_15_cents INTEGER NOT NULL,
                teto_variavel_cents INTEGER NOT NULL,
                colchao_cents INTEGER NOT NULL,
                colchao_meses TEXT NOT NULL,
                ocultar_saldos INTEGER NOT NULL,
                dia_fechamento_cartao INTEGER NOT NULL DEFAULT 8,
                dia_vencimento_cartao INTEGER NOT NULL DEFAULT 15,
                lembretes_ativos INTEGER NOT NULL DEFAULT 0,
                lembrete_hora INTEGER NOT NULL DEFAULT 9,
                lembrete_minuto INTEGER NOT NULL DEFAULT 0,
                lembrete_dias_antecedencia INTEGER NOT NULL DEFAULT 1,
                budget_allocation_json TEXT NOT NULL DEFAULT '',
                biometric_lock_enabled INTEGER NOT NULL DEFAULT 0,
                theme_mode TEXT NOT NULL DEFAULT 'SISTEMA',
                onboarding_completed INTEGER NOT NULL DEFAULT 0,
                mensal_unico INTEGER NOT NULL DEFAULT 0,
                dia_pagamento_unico INTEGER NOT NULL DEFAULT 1,
                dia_pagamento_q1 INTEGER NOT NULL DEFAULT 1,
                dia_pagamento_q2 INTEGER NOT NULL DEFAULT 15,
                handled_rollover_months TEXT NOT NULL DEFAULT '',
                last_backup_iso TEXT NOT NULL DEFAULT '',
                backup_reminder_snoozed_until_iso TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )

        createFixedIncomeTables(db)
        createCreditCardTable(db)
        createCreditInvoicePaymentsTable(db)
        createCustomCategoriesTable(db)
        createIndexes(db)
        seedInitialData(db)
    }

    private fun createCustomCategoriesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS custom_categories (
                id TEXT PRIMARY KEY,
                nome TEXT NOT NULL,
                layer TEXT NOT NULL,
                icon_key TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createCreditCardTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS credit_cards (
                id TEXT PRIMARY KEY,
                nome TEXT NOT NULL,
                dia_fechamento INTEGER NOT NULL CHECK(dia_fechamento BETWEEN 1 AND 31),
                dia_vencimento INTEGER NOT NULL CHECK(dia_vencimento BETWEEN 1 AND 31),
                is_default INTEGER NOT NULL DEFAULT 0,
                limite_cents INTEGER NOT NULL DEFAULT 0 CHECK(limite_cents >= 0),
                bank_preset_id TEXT NOT NULL DEFAULT 'CUSTOM',
                color_hex TEXT NOT NULL DEFAULT '',
                card_brand TEXT NOT NULL DEFAULT '',
                is_archived INTEGER NOT NULL DEFAULT 0,
                custom_initials TEXT NOT NULL DEFAULT '',
                last_digits TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
    }

    private fun createCreditInvoicePaymentsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS credit_invoice_payments (
                id TEXT PRIMARY KEY,
                card_id TEXT NOT NULL DEFAULT '',
                invoice_ym TEXT NOT NULL,
                payment_date_iso TEXT NOT NULL,
                amount_cents INTEGER NOT NULL CHECK(amount_cents >= 0),
                kind TEXT NOT NULL CHECK(kind IN ('FULL', 'PARTIAL', 'ADVANCE')),
                payment_method TEXT NOT NULL DEFAULT 'Pix',
                settled_tx_ids TEXT NOT NULL DEFAULT '[]',
                settled_fixed_keys TEXT NOT NULL DEFAULT '[]',
                generated_tx_ids TEXT NOT NULL DEFAULT '[]',
                observacao TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
    }

    private fun createFixedIncomeTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS fixed_incomes (
                id TEXT PRIMARY KEY,
                nome TEXT NOT NULL,
                categoria TEXT NOT NULL,
                valor_cents INTEGER NOT NULL CHECK(valor_cents >= 0),
                dia_recebimento INTEGER NOT NULL CHECK(dia_recebimento BETWEEN 1 AND 31),
                forma_recebimento TEXT NOT NULL,
                inicio_ym TEXT NOT NULL DEFAULT '',
                fim_ym TEXT NOT NULL DEFAULT '',
                card_id TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS fixed_income_receipts (
                receipt_key TEXT PRIMARY KEY,
                income_id TEXT NOT NULL REFERENCES fixed_incomes(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_goal_ledger_goal_id ON goal_ledger(goal_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_goal_ledger_data_iso ON goal_ledger(data_iso)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_transactions_data_iso ON transactions(data_iso)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_transactions_fatura_ym ON transactions(fatura_ym)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_transactions_installment_group_id ON transactions(installment_group_id)")
        if (hasColumn(db, "fixed_bill_payments", "bill_id")) {
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_fixed_bill_payments_bill_id ON fixed_bill_payments(bill_id)")
        }
        if (hasColumn(db, "fixed_income_receipts", "income_id")) {
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_fixed_income_receipts_income_id ON fixed_income_receipts(income_id)")
        }
        if (hasColumn(db, "transactions", "card_id")) {
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_transactions_card_id ON transactions(card_id)")
        }
        if (hasColumn(db, "credit_invoice_payments", "card_id")) {
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_credit_invoice_payments_card_id ON credit_invoice_payments(card_id)")
        }
        if (hasColumn(db, "credit_invoice_payments", "invoice_ym")) {
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_credit_invoice_payments_invoice_ym ON credit_invoice_payments(invoice_ym)")
        }
        if (hasColumn(db, "credit_invoice_payments", "payment_date_iso")) {
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_credit_invoice_payments_date ON credit_invoice_payments(payment_date_iso)")
        }
    }

    private fun seedInitialData(db: SQLiteDatabase) {
        val def = AppSettings()
        db.insert("settings", null, ContentValues().apply {
            put("id", 1)
            put("salario_01_cents", MoneyUtil.toCents(def.salarioDia01))
            put("salario_15_cents", MoneyUtil.toCents(def.salarioDia15))
            put("teto_variavel_cents", MoneyUtil.toCents(def.tetoVariavel))
            put("colchao_cents", MoneyUtil.toCents(def.colchaoValor))
            put("colchao_meses", def.colchaoMeses)
            put("ocultar_saldos", 0)
            put("dia_fechamento_cartao", def.diaFechamentoCartao)
            put("dia_vencimento_cartao", def.diaVencimentoCartao)
            put("lembretes_ativos", if (def.lembretesAtivos) 1 else 0)
            put("lembrete_hora", def.lembreteHora)
            put("lembrete_minuto", def.lembreteMinuto)
            put("lembrete_dias_antecedencia", def.lembreteDiasAntecedencia)
            // Grava JSON v2 vazio no seed para evitar fallback no formato legado
            put("budget_allocation_json", def.budgetAllocation.toJsonString())
            put("biometric_lock_enabled", if (def.biometricLockEnabled) 1 else 0)
            put("theme_mode", def.themeMode)
            put("onboarding_completed", 0)
            put("mensal_unico", if (def.mensalUnico) 1 else 0)
            put("dia_pagamento_unico", def.diaPagamentoUnico)
            put("dia_pagamento_q1", def.diaPagamentoQ1)
            put("dia_pagamento_q2", def.diaPagamentoQ2)
            put("handled_rollover_months", def.handledRolloverMonths)
            put("last_backup_iso", def.lastBackupIso)
            put("backup_reminder_snoozed_until_iso", def.backupReminderSnoozedUntilIso)
        })
    }

    private fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean {
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            if (nameIdx < 0) return false
            while (c.moveToNext()) {
                if (c.getString(nameIdx).equals(column, ignoreCase = true)) {
                    return true
                }
            }
        }
        return false
    }

    private fun addColumnIfMissing(
        db: SQLiteDatabase,
        table: String,
        column: String,
        definition: String
    ) {
        if (!hasColumn(db, table, column)) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            addColumnIfMissing(db, "fixed_bills", "inicio_ym", "TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3) {
            addColumnIfMissing(db, "transactions", "fatura_ym", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "transactions", "fatura_dia", "INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 4) {
            addColumnIfMissing(db, "transactions", "installment_group_id", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "settings", "dia_fechamento_cartao", "INTEGER NOT NULL DEFAULT 8")
            addColumnIfMissing(db, "settings", "dia_vencimento_cartao", "INTEGER NOT NULL DEFAULT 15")
            addColumnIfMissing(db, "settings", "lembretes_ativos", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "settings", "lembrete_hora", "INTEGER NOT NULL DEFAULT 9")
            addColumnIfMissing(db, "settings", "lembrete_minuto", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "settings", "lembrete_dias_antecedencia", "INTEGER NOT NULL DEFAULT 1")
        }
        if (oldVersion < 5) {
            addColumnIfMissing(db, "settings", "budget_allocation_json", "TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 7) {
            addColumnIfMissing(db, "settings", "biometric_lock_enabled", "INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 8) {
            addColumnIfMissing(db, "settings", "theme_mode", "TEXT NOT NULL DEFAULT 'SISTEMA'")
        }
        if (oldVersion < 9) {
            addColumnIfMissing(db, "settings", "onboarding_completed", "INTEGER NOT NULL DEFAULT 1")
        }
        if (oldVersion < 10) {
            addColumnIfMissing(db, "settings", "mensal_unico", "INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 11) {
            db.execSQL(
                """
                CREATE TABLE goal_ledger_new (
                    id TEXT PRIMARY KEY,
                    goal_id TEXT NOT NULL REFERENCES goals(id) ON DELETE CASCADE,
                    valor_cents INTEGER NOT NULL,
                    data_iso TEXT NOT NULL,
                    observacao TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO goal_ledger_new (id, goal_id, valor_cents, data_iso, observacao)
                SELECT id, goal_id, valor_cents, data_iso, observacao
                FROM goal_ledger
                WHERE goal_id IN (SELECT id FROM goals)
                ORDER BY rowid ASC
                """.trimIndent()
            )
            db.execSQL("DROP TABLE goal_ledger")
            db.execSQL("ALTER TABLE goal_ledger_new RENAME TO goal_ledger")
        }
        if (oldVersion < 12) {
            addColumnIfMissing(db, "settings", "dia_pagamento_unico", "INTEGER NOT NULL DEFAULT 1")
            db.execSQL(
                """
                CREATE TABLE fixed_bill_payments_new (
                    payment_key TEXT PRIMARY KEY,
                    bill_id TEXT NOT NULL REFERENCES fixed_bills(id) ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT OR IGNORE INTO fixed_bill_payments_new (payment_key, bill_id)
                SELECT payment_key, substr(payment_key, instr(payment_key, '|') + 1)
                FROM fixed_bill_payments
                WHERE instr(payment_key, '|') > 0
                  AND substr(payment_key, instr(payment_key, '|') + 1) IN (SELECT id FROM fixed_bills)
                """.trimIndent()
            )
            db.execSQL("DROP TABLE fixed_bill_payments")
            db.execSQL("ALTER TABLE fixed_bill_payments_new RENAME TO fixed_bill_payments")
        }
        if (oldVersion < 13) {
            addColumnIfMissing(db, "fixed_bills", "fim_ym", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "settings", "dia_pagamento_q1", "INTEGER NOT NULL DEFAULT 1")
            addColumnIfMissing(db, "settings", "dia_pagamento_q2", "INTEGER NOT NULL DEFAULT 15")
        }
        if (oldVersion < 14) {
            addColumnIfMissing(db, "settings", "handled_rollover_months", "TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 15) {
            addColumnIfMissing(db, "settings", "last_backup_iso", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "settings", "backup_reminder_snoozed_until_iso", "TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 16) {
            createFixedIncomeTables(db)
        }
        if (oldVersion < 17) {
            createCreditCardTable(db)
            addColumnIfMissing(db, "transactions", "card_id", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "fixed_bills", "card_id", "TEXT NOT NULL DEFAULT ''")
            var hasCards = false
            db.rawQuery("SELECT COUNT(*) FROM credit_cards", null).use { c ->
                if (c.moveToFirst()) hasCards = c.getLong(0) > 0L
            }
            if (!hasCards) {
                var fech = 8
                var venc = 15
                db.rawQuery("SELECT dia_fechamento_cartao, dia_vencimento_cartao FROM settings WHERE id = 1", null).use { c ->
                    if (c.moveToFirst()) {
                        fech = c.getInt(0).coerceIn(1, 31)
                        venc = c.getInt(1).coerceIn(1, 31)
                    }
                }
                db.insertWithOnConflict("credit_cards", null, ContentValues().apply {
                    put("id", DEFAULT_CREDIT_CARD_ID)
                    put("nome", "Cartão Principal")
                    put("dia_fechamento", fech)
                    put("dia_vencimento", venc)
                    put("is_default", 1)
                }, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }
        if (oldVersion < 18) {
            addColumnIfMissing(db, "transactions", "observacao", "TEXT NOT NULL DEFAULT ''")
            createCustomCategoriesTable(db)
        }
        if (oldVersion < 19) {
            addColumnIfMissing(db, "credit_cards", "limite_cents", "INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 20) {
            addColumnIfMissing(db, "credit_cards", "bank_preset_id", "TEXT NOT NULL DEFAULT 'CUSTOM'")
            addColumnIfMissing(db, "credit_cards", "color_hex", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "credit_cards", "card_brand", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "credit_cards", "is_archived", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "credit_cards", "custom_initials", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "credit_cards", "last_digits", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "transactions", "credit_entry_type", "TEXT NOT NULL DEFAULT 'PURCHASE'")
            addColumnIfMissing(db, "transactions", "origin_invoice_ym", "TEXT NOT NULL DEFAULT ''")
            createCreditInvoicePaymentsTable(db)
        }
        createIndexes(db)
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Permite downgrade seguro sem crash fatal caso o usuário instale APK anterior compatível
        createIndexes(db)
    }

    companion object {
        const val DATABASE_NAME = "financas_quinzenal_v2.db"
        const val DATABASE_VERSION = 20
    }
}
