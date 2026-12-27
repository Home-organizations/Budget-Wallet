package com.example.data.ai

data class ParsedInstallment(
    val merchant: String,
    val currentInstallment: Int? = null,
    val totalInstallments: Int? = null,
    val remainingMonths: Int? = null,
    val amount: Double
)

data class ParsedStatementPreview(
    val id: String = java.util.UUID.randomUUID().toString(),
    val fileName: String,
    val statementDueDate: String? = null,
    val totalDueAmount: Double? = null,
    val postCutoffTotal: Double? = null,
    val rlopInstallments: List<ParsedInstallment> = emptyList(),
    val targetYearMonth: String,
    val summaryAr: String,
    val modelUsed: String = "",
    val usedFallback: Boolean = false,
    val isApplied: Boolean = false
)
