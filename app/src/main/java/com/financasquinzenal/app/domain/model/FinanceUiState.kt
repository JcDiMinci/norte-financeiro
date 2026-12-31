package com.financasquinzenal.app.domain.model

data class FinanceUiState(
    val fixedBills: List<FixedBill> = emptyList(),
    val paidFixedKeys: Set<String> = emptySet(),
    val transactions: List<TransactionItem> = emptyList(),
    val goals: List<GoalItem> = emptyList(),
    val goalLedger: List<GoalLedgerItem> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val isLoading: Boolean = true,
    val fixedIncomes: List<FixedIncome> = emptyList(),
    val receivedFixedIncomeKeys: Set<String> = emptySet(),
    val creditCards: List<CreditCard> = emptyList(),
    val customCategories: List<CustomCategory> = emptyList(),
    val creditInvoicePayments: List<CreditInvoicePayment> = emptyList()
)
