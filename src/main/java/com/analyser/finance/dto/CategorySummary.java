package com.analyser.finance.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CategorySummary {
    private String category;
    private int count;
    private BigDecimal totalAmount;
    private BigDecimal averageAmount;
}
