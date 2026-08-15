package com.analyser.finance.controller;

import com.analyser.finance.dto.StatementSummary;
import com.analyser.finance.dto.Transaction;
import com.analyser.finance.service.StatementParserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/statements")
public class StatementUpload {

    @Autowired
    private StatementParserService statementParserService;

    @GetMapping("/hi")
    public String hi(){
        return "Hello From Statement Upload";
    }

    @PostMapping("/upload")
    public ResponseEntity<Map<String, Object>> uploadStatement(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "user_password", required = false) String user_password) {
        try {
            if (file.isEmpty()) {
                Map<String, Object> response = new HashMap<>();
                response.put("error", "File is empty");
                return ResponseEntity.badRequest().body(response);
            }

            // Check file type - be flexible with content type checking
            String contentType = file.getContentType();
            String filename = file.getOriginalFilename();

            // Accept either application/pdf content type or .pdf extension
            boolean isPdf = (contentType != null && contentType.contains("pdf")) ||
                    (filename != null && filename.toLowerCase().endsWith(".pdf"));

            if (!isPdf) {
                Map<String, Object> response = new HashMap<>();
                response.put("error", "Only PDF files are allowed");
                return ResponseEntity.badRequest().body(response);
            }

            // Parse PDF and extract transactions
            List<Transaction> transactions = statementParserService.parseStatementPDF(file, user_password);

            // Generate summary
            StatementSummary summary = statementParserService.generateSummary(transactions);

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("summary", summary);

            return ResponseEntity.ok(response);

        } catch (IOException e) {
            Map<String, Object> response = new HashMap<>();
            response.put("error", "Failed to process PDF: " + e.getMessage());
            return ResponseEntity.internalServerError().body(response);
        } catch (Exception e) {
            Map<String, Object> response = new HashMap<>();
            response.put("error", "An error occurred: " + e.getMessage());
            return ResponseEntity.internalServerError().body(response);
        }
    }

    @PostMapping("/analyze")
    public ResponseEntity<Map<String, Object>> analyzeStatement(@RequestParam("file") MultipartFile file,
                                                                @RequestParam(value = "user_password", required = false) String user_password) {
        try {
            if (file.isEmpty()) {
                Map<String, Object> response = new HashMap<>();
                response.put("error", "File is empty");
                return ResponseEntity.badRequest().body(response);
            }

            // Parse PDF and extract transactions
            List<Transaction> transactions = statementParserService.parseStatementPDF(file, user_password);

            // Generate summary with detailed breakdown
            StatementSummary summary = statementParserService.generateSummary(transactions);

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("totalTransactions", summary.getTotalTransactions());
            response.put("totalDebit", summary.getTotalDebit());
            response.put("totalCredit", summary.getTotalCredit());
            response.put("netAmount", summary.getNetAmount());
            response.put("transactions", summary.getTransactions());
            response.put("categoryBreakdown", summary.getCategoryBreakdown());

            return ResponseEntity.ok(response);

        } catch (IOException e) {
            Map<String, Object> response = new HashMap<>();
            response.put("error", "Failed to process PDF: " + e.getMessage());
            return ResponseEntity.internalServerError().body(response);
        } catch (Exception e) {
            Map<String, Object> response = new HashMap<>();
            response.put("error", "An error occurred: " + e.getMessage());
            return ResponseEntity.internalServerError().body(response);
        }
    }
}

