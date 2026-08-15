package com.analyser.finance.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Transaction {
    private LocalDate date;
    private String description;
    private BigDecimal amount;
    private String type; // DEBIT or CREDIT
    private String category;
    private BigDecimal openingBalanceAmount;// AUTO, GROCERY, UTILITIES, ENTERTAINMENT, HEALTHCARE, TRANSFER, OTHER
}
