package com.analyser.finance.service;

import com.analyser.finance.dto.Transaction;
import com.analyser.finance.dto.StatementSummary;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

public interface StatementParserService {
    List<Transaction> parseStatementPDF(MultipartFile file, String user_password) throws IOException;
    StatementSummary generateSummary(List<Transaction> transactions);
}
