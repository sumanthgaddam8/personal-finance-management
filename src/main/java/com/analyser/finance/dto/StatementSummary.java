package com.analyser.finance.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StatementSummary {
    private int totalTransactions;
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private BigDecimal netAmount;
    private List<Transaction> transactions;
    private Map<String, CategorySummary> categoryBreakdown;
}

