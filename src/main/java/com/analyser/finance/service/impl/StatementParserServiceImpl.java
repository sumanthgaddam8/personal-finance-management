package com.analyser.finance.service.impl;

import com.analyser.finance.dto.Transaction;
import com.analyser.finance.dto.StatementSummary;
import com.analyser.finance.dto.CategorySummary;
import com.analyser.finance.service.StatementParserService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import technology.tabula.*;
import technology.tabula.extractors.SpreadsheetExtractionAlgorithm;

import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Arrays;

@Service
public class StatementParserServiceImpl implements StatementParserService {

    private static final Logger logger = LoggerFactory.getLogger(StatementParserServiceImpl.class);
    private static final Map<String, String> CATEGORY_KEYWORDS = new HashMap<>();

    static {
        CATEGORY_KEYWORDS.put("FUEL|GAS|PETROL|SHELL|EXXON|BP|CHEVRON|PUMP", "AUTO");
        CATEGORY_KEYWORDS.put("GROCERY|SUPERMARKET|WALMART|COSTCO|WHOLE FOODS|TRADER|SAFEWAY|DMART|MORE|RELIANCE|BIG BAZAAR", "GROCERY");
        CATEGORY_KEYWORDS.put("ELECTRIC|WATER|GAS|UTILITY|POWER|BILL", "UTILITIES");
        CATEGORY_KEYWORDS.put("ZOMATO|SWIGGY|MOVIE|CINEMA|THEATER|RESTAURANT|PIZZA|BURGER|NETFLIX|SPOTIFY|GAME|FOOD|DINING|CAFE|HOTEL|HungerBox", "FOOD & DINING");
        CATEGORY_KEYWORDS.put("DOCTOR|HOSPITAL|PHARMACY|MEDICAL|CLINIC|HEALTH|APOLLO|FORTIS", "HEALTHCARE");
        CATEGORY_KEYWORDS.put("TRANSFER|WIRE|ACH|PAYMENT|UPI|IMPS|NEFT|RTGS|PAYTM|PHONEPE|GPAY|GOOGLE PAY", "TRANSFER");
        CATEGORY_KEYWORDS.put("AMAZON|FLIPKART|MYNTRA|SHOPPING|RETAIL|MEESHO", "SHOPPING");
        CATEGORY_KEYWORDS.put("UBER|OLA|RAPIDO|CAB|TAXI|METRO|TRANSPORT", "TRANSPORT");
        CATEGORY_KEYWORDS.put("SANKARA NETHRALAYA","MEDICAL EXPENSES");
    }

    // ─── Coordinate model ────────────────────────────────────────────────────

    /** A single glyph captured with its page coordinates. */
    private record PositionedText(String text, float x, float y, int page) {}

    /** Column boundaries detected from the header row. */
    private static class ColumnLayout {
        String name;
        float xStart;
        float xEnd;

        ColumnLayout(String name, float xStart, float xEnd) {
            this.name   = name;
            this.xStart = xStart;
            this.xEnd   = xEnd;
        }

        boolean contains(float x) { return x >= xStart && x <= xEnd; }

        @Override public String toString() {
            return String.format("Column[%s %.1f-%.1f]", name, xStart, xEnd);
        }
    }

    // ─── PDFBox custom stripper that captures TextPosition coordinates ────────

    private static class CoordinateTextStripper extends PDFTextStripper {

        final List<PositionedText> positions = new ArrayList<>();
        private int currentPage = 0;

        CoordinateTextStripper() throws IOException {
            super();
            setSortByPosition(true);
        }

        @Override
        public void processPage(PDPage page) throws IOException {
            currentPage++;
            super.processPage(page);
        }

        @Override
        protected void processTextPosition(TextPosition tp) {
            positions.add(new PositionedText(tp.getUnicode(), tp.getX(), tp.getY(), currentPage));
            super.processTextPosition(tp);
        }
    }

    // ─── Main entry point ────────────────────────────────────────────────────

    @Override
    public List<Transaction> parseStatementPDF(MultipartFile file, String user_password) throws IOException {
        List<Transaction> transactions = new ArrayList<>();
        try {
            PDDocument document = loadPDFDocument(file, user_password);
            if (document == null) return transactions;

            try (PDDocument doc = document) {
                logger.info("═══════════════════════════════════════════════════════");
                logger.info("✅ PDF opened: {}", file.getOriginalFilename());

                // ─── STEP 1: Try Tabula table extraction ───────────────────
//                transaction******tractTransactionsWithTabula(doc);

//                if (!transactions.isEmpty()) {
//                    logger.info("✅ Tabula extracted {} transactions", transactions.size());
//                    logger.info("═══════════════════════════════════════════════════════");
//                    return transactions;
//                }
//
//                logger.info("⚠️ Tabula found no tables, falling back to coordinate extraction");

                // ─── STEP 2: Fallback to coordinate-based extraction ───────
//                CoordinateTextStripper stripper = new CoordinateTextStripper();
//                Writer dummy = new StringWriter();
//                stripper.writeText(doc, dummy);
//                List<PositionedText> allPositions = stripper.positions;
//                logger.info("Collected {} glyph positions across {} page(s)",
//                        allPositions.size(), doc.getNumberOfPages());
//
//                if (allPositions.isEmpty()) {
//                    logger.warn("⚠️ No text positions – PDF may be image-based");
//                    return transactions;
//                }
//
//                List<List<PositionedText>> rows = groupIntoRows(allPositions);
//                logger.info("Grouped into {} text rows", rows.size());

//                List<ColumnLayout> columns = detectColumns(rows);
//                if (columns.isEmpty()) {
//                    logger.info("No column header detected – falling back to plain text");
                PDFTextStripper plain = new PDFTextStripper();
//                    plain.setSortByPosition(true);
                transactions = extractTransactions(plain.getText(doc));
//                } else {
//                    logger.info("Detected {} columns:", columns.size());
//                    columns.forEach(c -> logger.info("  {}", c));
//                    transactions = parseRowsWithColumns(rows, columns);
//                }

                logger.info("✅ Extracted {} transactions", transactions.size());
                logger.info("═══════════════════════════════════════════════════════");
            }
        } catch (IOException e) {
            logger.error("❌ ERROR reading PDF: {}", e.getMessage());
        }
        return transactions;
    }

    // ─── Tabula table extraction ─────────────────────────────────────────────

    private List<Transaction> extractTransactionsWithTabula(PDDocument document) {
        List<Transaction> transactions = new ArrayList<>();
        try {
            ObjectExtractor extractor = new ObjectExtractor(document);
            SpreadsheetExtractionAlgorithm algorithm = new SpreadsheetExtractionAlgorithm();

            PageIterator pageIterator = extractor.extract();
            int pageNum = 0;

            while (pageIterator.hasNext()) {
                pageNum++;
                Page page = pageIterator.next();
                List<Table> tables = algorithm.extract(page);

                logger.info("Page {}: Found {} table(s)", pageNum, tables.size());

                for (Table table : tables) {
                    List<List<RectangularTextContainer>> rows = table.getRows();
                    if (rows.isEmpty()) continue;

                    // Find header row and column indices
                    Map<String, Integer> columnIndices = detectTableColumns(rows.get(0));
                    if (columnIndices.isEmpty()) {
                        logger.debug("No recognized header in table, trying first data row");
                        continue;
                    }

                    logger.info("Table columns detected: {}", columnIndices.keySet());

                    // Parse data rows
                    for (int i = 1; i < rows.size(); i++) {
                        try {
                            Transaction txn = parseTableRow(rows.get(i), columnIndices);
                            if (txn != null) {
                                transactions.add(txn);
                                logger.debug("Row {}: {} {} {} on {}",
                                        i, txn.getType(), txn.getAmount(), txn.getDescription(), txn.getDate());
                            }
                        } catch (Exception e) {
                            logger.debug("Skipping row {}: {}", i, e.getMessage());
                        }
                    }
                }
            }
//            extractor.close();
        } catch (Exception e) {
            logger.warn("Tabula extraction failed: {}", e.getMessage());
        }
        return transactions;
    }

    private Map<String, Integer> detectTableColumns(List<RectangularTextContainer> headerRow) {
        Map<String, Integer> indices = new HashMap<>();

        for (int i = 0; i < headerRow.size(); i++) {
            String cellText = headerRow.get(i).getText().trim().toUpperCase();

            if (cellText.contains("DATE") || cellText.contains("TXN")) {
                indices.put("DATE", i);
            } else if (cellText.contains("MODE") || cellText.contains("TYPE")) {
                indices.put("MODE", i);
            } else if (cellText.contains("PARTICULARS") || cellText.contains("DESCRIPTION") ||
                    cellText.contains("NARRATION") || cellText.contains("DETAILS")) {
                indices.put("DESCRIPTION", i);
            } else if (cellText.contains("WITHDRAWAL") || cellText.contains("DEBIT") || cellText.contains("DR")) {
                indices.put("WITHDRAWAL", i);
            } else if (cellText.contains("DEPOSIT") || cellText.contains("CREDIT") || cellText.contains("CR")) {
                indices.put("DEPOSIT", i);
            } else if (cellText.contains("BALANCE")) {
                indices.put("BALANCE", i);
            }
        }

        return indices;
    }

    private Transaction parseTableRow(List<RectangularTextContainer> row, Map<String, Integer> columnIndices) {
        if (row.isEmpty()) return null;

        // Extract date
        Integer dateIdx = columnIndices.get("DATE");
        if (dateIdx == null || dateIdx >= row.size()) return null;

        String dateStr = row.get(dateIdx).getText().trim();
        LocalDate date = parseDate(dateStr);
        if (date == null) return null;

        // Extract description
        Integer descIdx = columnIndices.get("DESCRIPTION");
        String description = "";
        if (descIdx != null && descIdx < row.size()) {
            description = row.get(descIdx).getText().trim();
        }

        // If description is empty, try MODE column
        if (description.isEmpty()) {
            Integer modeIdx = columnIndices.get("MODE");
            if (modeIdx != null && modeIdx < row.size()) {
                description = row.get(modeIdx).getText().trim();
            }
        }

        // Extract amounts
        Integer withdrawalIdx = columnIndices.get("WITHDRAWAL");
        Integer depositIdx = columnIndices.get("DEPOSIT");

        BigDecimal withdrawal = null;
        BigDecimal deposit = null;

        if (withdrawalIdx != null && withdrawalIdx < row.size()) {
            withdrawal = parseAmount(row.get(withdrawalIdx).getText().trim());
        }

        if (depositIdx != null && depositIdx < row.size()) {
            deposit = parseAmount(row.get(depositIdx).getText().trim());
        }

        // Determine transaction type and amount
        String type;
        BigDecimal amount;

        if (deposit != null && deposit.compareTo(BigDecimal.ZERO) > 0) {
            type = "CREDIT";
            amount = deposit;
        } else if (withdrawal != null && withdrawal.compareTo(BigDecimal.ZERO) > 0) {
            type = "DEBIT";
            amount = withdrawal;
        } else {
            return null; // No valid amount
        }

        // Categorize
        String category = categorizeTransaction(description);

        return Transaction.builder()
                .date(date)
                .description(description.isEmpty() ? (type.equals("CREDIT") ? "Credit" : "Debit") : description)
                .amount(amount)
                .type(type)
                .category(category)
                .build();
    }

    // ─── Row grouping ─────────────────────────────────────────────────────────

    private List<List<PositionedText>> groupIntoRows(List<PositionedText> positions) {
        positions.sort(Comparator.comparingInt(PositionedText::page)
                .thenComparingDouble(PositionedText::y)
                .thenComparingDouble(PositionedText::x));

        List<List<PositionedText>> rows = new ArrayList<>();
        List<PositionedText> currentRow = new ArrayList<>();
        float lastY = Float.MIN_VALUE;
        int lastPage = -1;
        final float ROW_TOLERANCE = 3.0f;

        for (PositionedText tp : positions) {
            if (tp.page() != lastPage || Math.abs(tp.y() - lastY) > ROW_TOLERANCE) {
                if (!currentRow.isEmpty()) rows.add(currentRow);
                currentRow = new ArrayList<>();
                lastY = tp.y();
                lastPage = tp.page();
            }
            currentRow.add(tp);
        }
        if (!currentRow.isEmpty()) rows.add(currentRow);
        return rows;
    }

    /** Assembles a row's glyphs into a string, inserting spaces at X-gaps. */
    private String rowToString(List<PositionedText> row) {
        List<PositionedText> sorted = new ArrayList<>(row);
        sorted.sort(Comparator.comparingDouble(PositionedText::x));
        StringBuilder sb = new StringBuilder();
        float prevX = -1;
        for (PositionedText tp : sorted) {
            if (prevX >= 0 && tp.x() - prevX > 4.0f) sb.append(' ');
            sb.append(tp.text());
            prevX = tp.x() + 5;
        }
        return sb.toString().trim();
    }

    /** Returns only the glyphs who**** coordinate falls inside the column bounds. */
    private String columnText(List<PositionedText> row, ColumnLayout col) {
        List<PositionedText> inCol = row.stream()
                .filter(tp -> col.contains(tp.x()))
                .sorted(Comparator.comparingDouble(PositionedText::x))
                .toList();
        if (inCol.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        float prevX = -1;
        for (PositionedText tp : inCol) {
            if (prevX >= 0 && tp.x() - prevX > 4.0f) sb.append(' ');
            sb.append(tp.text());
            prevX = tp.x() + 5;
        }
        return sb.toString().trim();
    }

    // ─── Column detection ─────────────────────────────────────────────────────

    private static final List<String> KNOWN_HEADERS = List.of(
            "DATE", "MODE", "PARTICULARS", "NARRATION", "DESCRIPTION",
            "DEPOSITS", "DEPOSIT", "CREDIT", "WITHDRAWALS", "WITHDRAWAL", "DEBIT", "BALANCE"
    );

    private List<ColumnLayout> detectColumns(List<List<PositionedText>> rows) {
        for (List<PositionedText> row : rows) {
            String rowText = rowToString(row).toUpperCase();
            long matches = KNOWN_HEADERS.stream().filter(rowText::contains).count();
            if (matches >= 3) {
                logger.info("Header row detected: \"{}\"", rowText);
                return buildColumnLayout(row);
            }
        }
        return Collections.emptyList();
    }

    /**
     * Tokenises the header row into words, keeps those matching KNOWN_HEADERS,
     * and builds column X-boundaries from those word start positions.
     */
    private List<ColumnLayout> buildColumnLayout(List<PositionedText> headerRow) {
        record Word(String text, float x) {}
        List<Word> words = new ArrayList<>();

        List<PositionedText> sorted = new ArrayList<>(headerRow);
        sorted.sort(Comparator.comparingDouble(PositionedText::x));

        StringBuilder buf = new StringBuilder();
        float wordStartX = sorted.isEmpty() ? 0 : sorted.getFirst().x();
        float prevX = -1;

        for (PositionedText tp : sorted) {
            if (prevX >= 0 && tp.x() - prevX > 4.0f) {
                if (!buf.isEmpty()) {
                    words.add(new Word(buf.toString().toUpperCase(), wordStartX));
                    buf.setLength(0);
                }
                wordStartX = tp.x();
            }
            buf.append(tp.text());
            prevX = tp.x() + 5;
        }
        if (!buf.isEmpty()) words.add(new Word(buf.toString().toUpperCase(), wordStartX));

        List<Word> headers = words.stream()
                .filter(w -> KNOWN_HEADERS.contains(w.text()))
                .sorted(Comparator.comparingDouble(Word::x))
                .toList();

        if (headers.isEmpty()) return Collections.emptyList();

        List<ColumnLayout> cols = new ArrayList<>();
        for (int i = 0; i < headers.size(); i++) {
            float xStart = headers.get(i).x() - 10;
            float xEnd   = (i + 1 < headers.size()) ? headers.get(i + 1).x() - 1 : 1000f;
            cols.add(new ColumnLayout(headers.get(i).text(), xStart, xEnd));
        }
        return cols;
    }

    // ─── Row → Transaction parsing ────────────────────────────────────────────

//    private List<Transaction> parseRowsWithColumns(List<List<PositionedText>> rows,
//                                                    List<ColumnLayout> columns) {
//        List<Transaction> transactions = new ArrayList<>();
//        Pattern datePattern = Pattern.compile("(\\d{1,2}[/\\-]\\d{1,2}[/\\-]\\d{2,4})");
//
//        ColumnLayout dateCol     = findColumn(columns, "DATE");
//        ColumnLayout descCol     = findColumn(columns, "PARTICULARS", "NARRATION", "DESCRIPTION");
//        ColumnLayout depositCol  = findColumn(columns, "DEPOSITS", "DEPOSIT", "CREDIT");
//        ColumnLayout withdrawCol = findColumn(columns, "WITHDRAWALS", "WITHDRAWAL", "DEBIT");
//        ColumnLayout balanceCol  = findColumn(columns, "BALANCE");
//
//        logger.info("Column mapping → date={} desc={} deposit={} withdraw={} balance={}",
//                nameOf(dateCol), nameOf(descCol), nameOf(depositCol),
//                nameOf(withdrawCol), nameOf(balanceCol));
//
//        for (List<PositionedText> row : rows) {
//            try {
//                String dateCell = dateCol != null ? columnText(row, dateCol) : rowToString(row);
//                Matcher dm = datePattern.matcher(dateCell);
//                if (!dm.find()) continue;
//
//                LocalDate date = parseDate(dm.group(1));
//                if (date == null) continue;
//
//                String description = descCol != null ? columnText(row, descCol) : "";
//                if (description.isBlank()) description = rowToString(row);
//
//                String depositStr  = depositCol  != null ? columnText(row, depositCol)  : "";
//                String withdrawStr = withdrawCol != null ? columnText(row, withdrawCol) : "";
//                String balanceStr  = balanceCol  != null ? columnText(row, balanceCol)  : "";
//
//                logger.debug("Row → date={} desc='{}' dep='{}' wdl='{}' bal='{}'",
//                        date, description, depositStr, withdrawStr, balanceStr);
//
//                BigDecimal deposit  = parseAmount(depositStr);
//                BigDecimal withdraw = parseAmount(withdrawStr);
//
//                if (deposit != null && deposit.compareTo(BigDecimal.ZERO) > 0)
//                    transactions.add(buildTransaction(date, description, deposit, "CREDIT", balanceStr));
//                if (withdraw != null && withdraw.compareTo(BigDecimal.ZERO) > 0)
//                    transactions.add(buildTransaction(date, description, withdraw, "DEBIT", balanceStr));
//                if (deposit == null && withdraw == null) {
//                    String rowText = rowToString(row);
//                    String type = rowText.toUpperCase().contains("CR") ? "CREDIT" : "DEBIT";
//                    BigDecimal amount = extractLastAmount(rowText);
//                    if (amount != null)
//                        transactions.add(buildTransaction(date, description, amount, type, balanceStr));
//                }
//            } catch (Exception e) {
//                logger.debug("Skipping row: {}", e.getMessage());
//            }
//        }
//        return transactions;
//    }

//    private Transaction buildTransaction(LocalDate date, String description,
//                                         BigDecimal amount, String type, String balanceStr) {
//        return Transaction.builder()
//                .date(date)
//                .description(description.isBlank() ? ("CREDIT".equals(type) ? "Deposit" : "Withdrawal") : description)
//                .amount(amount)
//                .type(type)
//                .category(categorizeTransaction(description))
//                .build();
//    }

    // ─── Column lookup helpers ────────────────────────────────────────────────

//    private ColumnLayout findColumn(List<ColumnLayout> cols, String... names) {
//        for (String name : names)
//            for (ColumnLayout col : cols)
//                if (col.name.equalsIgnoreCase(name)) return col;
//        return null;
//    }

//    private String nameOf(ColumnLayout col) { return col == null ? "n/a" : col.name; }

    // ─── Amount parsing ───────────────────────────────────────────────────────

    private static final Pattern AMOUNT_PATTERN =
            Pattern.compile("[0-9]{1,10}(?:[,.]\\d{2,3})*[,.]\\d{2}");

    private BigDecimal parseAmount(String s) {
        if (s == null || s.isBlank()) return null;
        Matcher m = AMOUNT_PATTERN.matcher(s);
        if (!m.find()) return null;
        try {
            return new BigDecimal(m.group().replaceAll(",(?=\\d{3})", "").replace(",", "."));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private BigDecimal extractLastAmount(String text) {
        Matcher m = AMOUNT_PATTERN.matcher(text);
        String last = null;
        while (m.find()) last = m.group();
        return last != null ? parseAmount(last) : null;
    }

    // ─── PDF loading ──────────────────────────────────────────────────────────

    private PDDocument loadPDFDocument(MultipartFile file, String user_password) throws IOException {
        try {
            if (user_password != null && !user_password.isEmpty()) {
                return PDDocument.load(file.getBytes(), user_password);
            } else {
                return PDDocument.load(file.getBytes());
            }
        } catch (IOException e) {
            if (e.getMessage() != null &&
                    (e.getMessage().contains("encryption") ||
                            e.getMessage().contains("permission") ||
                            e.getMessage().contains("password"))) {
                logger.warn("⚠️ PDF is password-protected");
                if (user_password != null && !user_password.isEmpty()) {
                    try {
                        return PDDocument.load(file.getBytes(), user_password);
                    } catch (IOException ex) {
                        logger.error("Incorrect password: {}", ex.getMessage());
                        return null;
                    }
                }
                logger.error("❌ No password provided");
                return null;
            }
            throw e;
        }
    }

    // ─── Fallback: plain text extraction ─────────────────────────────────────

    /**
     * Entry point for fallback (no column layout found).
     * Tries the Indian bank statement format first, then falls back to
     * generic date-boundary line parsing.
     */
    private List<Transaction> extractTransactions(String text) {
        String[] lines = text.split("\n");
        logger.info("Fallback: parsing {} lines", lines.length);

        List<Transaction> txns = parseIndianBankFormat(lines);
        if (!txns.isEmpty()) {
            logger.info("Parsed {} transactions using Indian bank format", txns.size());
            return txns;
        }
        return null;
        // Generic fallback
//        Pattern dateP   = Pattern.compile("\\b(\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4})\\b");
//        Pattern amountP = Pattern.compile("\\b([0-9]{1,10}(?:[.,][0-9]{2})?)\\b");
//        return parseFlexibleStatement(lines, dateP, amountP);
    }

    /**
     * Parses bank statements where each transaction is structured as:
     * <pre>
     *   {date}  [{text on same line}]
     *   {description line 1}
     *   {description line 2}  ...
     *   {debit/credit amount}  {running balance}   ← "amount line"
     * </pre>
     * The "amount line" is a line containing exactly two decimal numbers
     * (e.g. {@code 579.00 19,270.97}). The first is the transaction amount;
     * the second is the running balance. Balance change direction (↑/↓)
     * determines CREDIT vs DEBIT.
     */
    private static final Pattern DATE_START_PAT =
            Pattern.compile("^(\\d{1,2}[/\\-]\\d{1,2}[/\\-]\\d{2,4})(.*)$");
    private static final Pattern AMOUNT_BALANCE_LINE_PAT =
            Pattern.compile("^(\\d{1,10}(?:,\\d{2,3})*\\.\\d{2})\\s+(\\d{1,10}(?:,\\d{2,3})*\\.\\d{2})\\s*$");
    private static final Pattern BF_LINE_PAT = Pattern.compile(
            "^(B/F|B/O)\\s+(\\d{1,10}(?:,\\d{2,3})*\\.\\d{2})\\s*$",
            Pattern.CASE_INSENSITIVE
    );
    private List<Transaction> parseIndianBankFormat(String[] lines) {
        // Require at least one "amount balance" line to use this parser
        long amountLineCount = Arrays.stream(lines)
                .filter(l -> AMOUNT_BALANCE_LINE_PAT.matcher(l.trim()).matches())
                .count();
        if (amountLineCount == 0) {
            // However, if there's an explicit B/F line with a single amount, still allow parsing.
            boolean hasBF = Arrays.stream(lines).anyMatch(l -> l.toUpperCase().contains("B/F") || l.toUpperCase().contains("B/O"));
            if (!hasBF) return Collections.emptyList();
        }

        List<Transaction> transactions = new ArrayList<>();
        LocalDate currentDate = null;
        List<String> descLines = new ArrayList<>();
        BigDecimal prevBalance = null;

        Pattern singleAmountAtEnd = Pattern.compile("(\\d{1,10}(?:,\\d{2,3})*\\.\\d{2})\\s*$");

        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            String upper = line.toUpperCase();

            // 1) Date line -> start new transaction (may carry inline info)
            Matcher dm = DATE_START_PAT.matcher(line);
            if (dm.matches()) {
                LocalDate newDate = parseDate(dm.group(1));
                if (newDate != null) {
                    currentDate = newDate;
//                    descLines.clear();

                    String rest = dm.group(2).trim();

                    // Opening balance inline: "B/F 19,849.97" or similar
                    if (!rest.isEmpty()) {
//                        && (rest.toUpperCase().contains("B/F") || rest.toUpperCase().contains("B/O"))
                        Matcher inlineAb = AMOUNT_BALANCE_LINE_PAT.matcher(rest);
                        if (!inlineAb.matches()) {
                            // Try a looser search: description text + "amount balance" at end
                            Pattern trailingAb = Pattern.compile(
                                    "^(.*?)\\s+(\\d{1,10}(?:,\\d{2,3})*\\.\\d{2})\\s+(\\d{1,10}(?:,\\d{2,3})*\\.\\d{2})\\s*$");
                            Matcher tm = trailingAb.matcher(rest);
                            if (tm.matches()) {
                                String desc = tm.group(1).trim();
                                BigDecimal amt = parseClean(tm.group(2));
                                BigDecimal bal = parseClean(tm.group(3));

                                String type = "DEBIT";
                                if (prevBalance != null && bal != null && bal.compareTo(prevBalance) > 0)
                                    type = "CREDIT";
                                else if (rest.toUpperCase().contains("CR")) type = "CREDIT";
                                else if (rest.toUpperCase().contains("DR")) type = "DEBIT";

                                prevBalance = bal;
                                if (amt != null && amt.compareTo(BigDecimal.ZERO) > 0) {
                                    transactions.add(Transaction.builder()
                                            .date(currentDate)
                                            .description(desc.isBlank() ? "Txn" : desc)
                                            .amount(amt)
                                            .type(type)
                                            .category(categorizeTransaction(desc))
                                            .build());
                                }
                                descLines.clear();
                                continue;
                            }
                        }
                        // 2) Explicit opening balance only when B/F or B/O is present
                        String restUpper = rest.toUpperCase();
                        if (restUpper.contains("B/F") || restUpper.contains("B/O")) {
                            Matcher bfm = BF_LINE_PAT.matcher(rest);
                            if (bfm.matches()) {
                                String description = bfm.group(1).toUpperCase();
                                BigDecimal openingBalance  = parseClean(bfm.group(2));
                                prevBalance = openingBalance;
                                transactions.add(Transaction.builder()
                                        .date(currentDate)
                                        .description(description)
                                        .amount(BigDecimal.ZERO)
                                        .type("OPENING_BALANCE")
                                        .category("Opening Balance")
                                        .openingBalanceAmount(openingBalance)
                                        .build());
                            }
                            continue;
                        }

                        // 3) Otherwise, keep rest as first description piece
                        descLines.add(rest);
                        continue;
                    }

                    // Inline amount-balance pair on same date line -> treat as immediate transaction
                    Matcher inlineAb = AMOUNT_BALANCE_LINE_PAT.matcher(rest);
                    if (inlineAb.matches()) {
                        BigDecimal amount  = parseClean(inlineAb.group(1));
                        BigDecimal balance = parseClean(inlineAb.group(2));
                        String description = rest.replaceAll("\\b" + Pattern.quote(inlineAb.group(1)) + "\\b", "")
                                .replaceAll("\\b" + Pattern.quote(inlineAb.group(2)) + "\\b", "")
                                .replaceAll("(?i)\\b(DR|CR|DEBIT|CREDIT)\\b", "")
                                .replaceAll("\\s+", " ").trim();
                        if (description.isBlank()) description = "Txn";

                        String type = "DEBIT";
                        if (prevBalance != null && balance != null && balance.compareTo(prevBalance) > 0) type = "CREDIT";
                        else if (rest.toUpperCase().contains("CR")) type = "CREDIT";
                        else if (rest.toUpperCase().contains("DR")) type = "DEBIT";

                        prevBalance = balance;
                        if (amount != null && amount.compareTo(BigDecimal.ZERO) > 0) {
                            transactions.add(Transaction.builder()
                                    .date(currentDate)
                                    .description(description)
                                    .amount(amount)
                                    .type(type)
                                    .category(categorizeTransaction(description))
                                    .build());
                        }
                        continue;
                    }

                    // Otherwise, treat rest as first description piece (if not opening / inline)
                    if (!rest.isEmpty()) descLines.add(rest);
                    continue;
                }
            }

            // 2) Amount-balance line -> closes current transaction
            Matcher abm = AMOUNT_BALANCE_LINE_PAT.matcher(line);
            if (abm.matches() && currentDate != null) {
                BigDecimal amount  = parseClean(abm.group(1));
                BigDecimal balance = parseClean(abm.group(2));

                // Determine type using balance movement when possible
                String type = "DEBIT";
                if (prevBalance != null && balance != null && balance.compareTo(prevBalance) > 0) {
                    type = "CREDIT";
                }
//                else {
                // fallback to markers in description lines
//                    String joinedDescUpper = String.join(" ", descLines).toUpperCase();
//                    if (joinedDescUpper.contains("CR") || joinedDescUpper.contains("CREDIT")) type = "CREDIT";
//                    if (joinedDescUpper.contains("DR") || joinedDescUpper.contains("DEBIT")) type = "DEBIT";
//                }

                prevBalance = balance;

                String description = String.join(" ", descLines).trim();
                if (description.isBlank()) description = (type.equals("CREDIT") ? "Credit" : "Debit");

                if (amount != null && amount.compareTo(BigDecimal.ZERO) > 0) {
                    transactions.add(Transaction.builder()
                            .date(currentDate)
                            .description(description)
                            .amount(amount)
                            .type(type)
                            .category(categorizeTransaction(description))
                            .build());
                }
                descLines.clear();
                continue;
            }

//            // 3) Opening balance standalone line like "B/F 19,849.97"
//            if ((upper.startsWith("B/F") || upper.startsWith("B/O") || upper.contains(" B/F ") || upper.contains(" B/O ")) ) {
//                Matcher m = singleAmountAtEnd.matcher(line);
//                if (m.find()) {
//                    BigDecimal bal = parseClean(m.group(1));
//                    prevBalance = bal;
//                    // Use currentDate if present, else skip date-less opening balance
//                    if (currentDate != null) {
//                        transactions.add(Transaction.builder()
//                                .date(currentDate)
//                                .description("B/F")
//                                .amount(BigDecimal.ZERO)
//                                .type("OPENING_BALANCE")
//                                .category("Opening Balance")
//                                .build());
//                    }
//                }
//                continue;
//            }

            // 4) Description/continuation lines for current transaction
            if (currentDate != null) {
                // If the line looks like a stray single amount (likely a balance) at end, capture prevBalance
                Matcher single = singleAmountAtEnd.matcher(line);
                if (single.find() && descLines.isEmpty()) {
                    // treat as balance-only line (update prevBalance) but don't create a txn
                    prevBalance = parseClean(single.group(1));
                    continue;
                }
                descLines.add(line);
            }
        }

        return transactions;
    }

    /** Parses a number string that may use Indian comma formatting (e.g. "19,270.97"). */
    private BigDecimal parseClean(String s) {
        if (s == null || s.isBlank()) return null;
        try { return new BigDecimal(s.replace(",", "")); }
        catch (NumberFormatException e) { return null; }
    }

//    private List<Transaction> parseFlexibleStatement(String[] lines, Pattern dateP, Pattern amountP) {
//        List<Transaction> transactions = new ArrayList<>();
//        List<String> buffer = new ArrayList<>();
//
//        for (String raw : lines) {
//            String line = raw.trim();
//            if (line.length() < 5) continue;
//            Matcher dm = dateP.matcher(line);
//            if (dm.find()) {
//                if (!buffer.isEmpty()) {
//                    Transaction tx = parseTransactionFromText(String.join(" ", buffer), dateP, amountP);
//                    if (tx != null) transactions.add(tx);
//                    buffer.clear();
//                }
//                buffer.add(line);
//            } else if (!buffer.isEmpty()) {
//                buffer.add(line);
//            }
//        }
//        if (!buffer.isEmpty()) {
//            Transaction tx = parseTransactionFromText(String.join(" ", buffer), dateP, amountP);
//            if (tx != null) transactions.add(tx);
//        }
//        return transactions;
//    }

//    private Transaction parseTransactionFromText(String text, Pattern dateP, Pattern amountP) {
//        try {
//            Matcher dm = dateP.matcher(text);
//            if (!dm.find()) return null;
//            LocalDate date = parseDate(dm.group(1));
//            if (date == null) return null;
//
//            Matcher am = amountP.matcher(text);
//            String lastAmt = null;
//            while (am.find()) lastAmt = am.group(1);
//            if (lastAmt == null) return null;
//
//            BigDecimal amount = new BigDecimal(lastAmt.replace(",", "."));
//            String type = (text.toUpperCase().contains("DR") || text.toUpperCase().contains("DEBIT")
//                           || text.contains("-")) ? "DEBIT" : "CREDIT";
//            String description = extractDescription(text, dm.group(1), lastAmt);
//            if (description.length() < 2) return null;
//
//            return Transaction.builder()
//                    .date(date).description(description)
//                    .amount(amount).type(type)
//                    .category(categorizeTransaction(description))
//                    .build();
//        } catch (Exception e) {
//            logger.debug("Error parsing: {} – {}", text, e.getMessage());
//            return null;
//        }
//    }

    // ─── Date parsing ─────────────────────────────────────────────────────────

    private LocalDate parseDate(String dateStr) {
        if (dateStr == null || dateStr.trim().isEmpty()) return null;

        // Common Indian bank formats first
        for (String fmt : new String[]{
                "dd-MM-yyyy", "dd/MM/yyyy", "d-M-yyyy", "d/M/yyyy",
                "dd-MM-yy", "dd/MM/yy", "d-M-yy", "d/M/yy",
                "yyyy-MM-dd", "yyyy/MM/dd",
                "M/d/yyyy","MM/dd/yyyy","d/M/yyyy",
                "M-d-yyyy","MM-dd-yyyy",
                "d MMM yyyy","dd MMM yyyy"}) {
            try {
                return LocalDate.parse(dateStr.trim(), DateTimeFormatter.ofPattern(fmt));
            } catch (Exception ignored) {}
        }
        return null;
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private String extractDescription(String line, String date, String amount) {
        return line
                .replaceAll("\\b" + Pattern.quote(date) + "\\b", "")
                .replaceAll("\\b" + Pattern.quote(amount) + "\\b", "")
                .replaceAll("(?i)\\b(DR|CR|DEBIT|CREDIT)\\b", "")
                .replaceAll("\\s+", " ").trim()
                .replaceAll("^[^a-zA-Z0-9]*", "")
                .replaceAll("[^a-zA-Z0-9]*$", "");
    }

    private String categorizeTransaction(String description) {
        String upper = description.toUpperCase();
        for (Map.Entry<String, String> entry : CATEGORY_KEYWORDS.entrySet())
            if (Pattern.compile(entry.getKey()).matcher(upper).find()) return entry.getValue();
        return "OTHER";
    }

    // ─── Summary ─────────────────────────────────────────────────────────────

    @Override
    public StatementSummary generateSummary(List<Transaction> transactions) {
        BigDecimal totalDebit  = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        Map<String, CategorySummary> breakdown = new LinkedHashMap<>();

        for (Transaction tx : transactions) {
            if ("DEBIT".equals(tx.getType())) totalDebit  = totalDebit.add(tx.getAmount());
            else if("OPENING_BALANCE".equals(tx.getType()))
            {
                totalCredit = totalCredit.add(tx.getOpeningBalanceAmount());
            }
            else {
                totalCredit = totalCredit.add(tx.getAmount());
            }

            breakdown.putIfAbsent(tx.getCategory(), CategorySummary.builder()
                    .category(tx.getCategory()).count(0).totalAmount(BigDecimal.ZERO).build());
            CategorySummary cs = breakdown.get(tx.getCategory());
            cs.setCount(cs.getCount() + 1);
            cs.setTotalAmount(cs.getTotalAmount().add(tx.getAmount()));
        }

        breakdown.values().forEach(cs -> {
            if (cs.getCount() > 0)
                cs.setAverageAmount(cs.getTotalAmount()
                        .divide(new BigDecimal(cs.getCount()), 2, java.math.RoundingMode.HALF_UP));
        });

        return StatementSummary.builder()
                .totalTransactions(transactions.size())
                .totalDebit(totalDebit).totalCredit(totalCredit)
                .netAmount(totalCredit.subtract(totalDebit))
                .transactions(transactions)
                .categoryBreakdown(breakdown)
                .build();
    }
}

