package dev.prashant.finance.transaction.importing;

import dev.prashant.finance.transaction.TransactionCategory;
import dev.prashant.finance.transaction.TransactionDirection;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class CsvPreviewService {

    private static final int MAX_BYTES = 1_000_000;
    private static final int MAX_ROWS = 1_000;
    private static final DateTimeFormatter US_DATE = DateTimeFormatter.ofPattern("MM/dd/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Map<String, String> ALIASES = aliases();
    private static final Set<String> FIELDS = Set.of("postedDate", "merchant", "description", "amount",
            "debit", "credit", "externalId", "category", "currency");

    public PreviewResponse preview(MultipartFile file) throws IOException {
        return preview(file, Map.of());
    }

    public PreviewResponse preview(MultipartFile file, Map<String, String> columnOverrides) throws IOException {
        return preview(file, columnOverrides, AmountConvention.NEGATIVE_DEBIT, CsvDateFormat.AUTO);
    }

    public List<String> headers(MultipartFile file) throws IOException {
        validateFile(file);
        try (var reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8);
             CSVParser parser = csvFormat().parse(reader)) {
            return parser.getHeaderNames();
        }
    }

    public PreviewResponse preview(MultipartFile file, Map<String, String> columnOverrides,
                                   AmountConvention amountConvention, CsvDateFormat dateFormat) throws IOException {
        validateFile(file);
        try (var reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8);
             CSVParser parser = csvFormat().parse(reader)) {
            List<String> headers = parser.getHeaderNames();
            Map<String, String> mapping = detectColumns(headers, columnOverrides);
            applyOverrides(mapping, headers, columnOverrides);
            validateMapping(mapping);

            List<PreviewRow> rows = new ArrayList<>();
            List<RowError> errors = new ArrayList<>();
            int count = 0;
            for (CSVRecord record : parser) {
                if (++count > MAX_ROWS) {
                    throw new IllegalArgumentException("CSV file exceeds the 1,000 row preview limit");
                }
                long rowNumber = count + 1L;
                if (!record.isConsistent()) {
                    errors.add(new RowError(rowNumber, "Column count differs from header"));
                    continue;
                }
                try {
                    rows.add(parseRow(record, mapping, rowNumber, amountConvention, dateFormat));
                } catch (IllegalArgumentException exception) {
                    errors.add(new RowError(rowNumber, exception.getMessage()));
                }
            }
            if (count == 0) {
                throw new IllegalArgumentException("CSV file has no transaction rows");
            }
            String amountAssumption = mapping.containsKey("amount")
                    ? "Signed Amount convention: " + amountConvention
                    : "Debit/Credit columns: each value is a positive amount";
            return new PreviewResponse(headers, mapping, List.of(
                    amountAssumption,
                    "Date format: " + dateFormat,
                    "Missing category defaults to OTHER; currency defaults to USD"), rows, errors);
        }
    }

    private static void validateFile(MultipartFile file) {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("CSV file is empty");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("CSV file exceeds the 1 MB preview limit");
        }
    }

    private static CSVFormat csvFormat() {
        return CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .get();
    }

    private static Map<String, String> detectColumns(List<String> headers, Map<String, String> overrides) {
        Map<String, String> mapping = new LinkedHashMap<>();
        for (String header : headers) {
            String normalized = header.replace("\uFEFF", "").toLowerCase(Locale.ROOT)
                    .replaceAll("[^a-z0-9]", "");
            String field = ALIASES.get(normalized);
            if (field != null && mapping.putIfAbsent(field, header) != null && !overrides.containsKey(field)) {
                throw new IllegalArgumentException("Multiple columns map to " + field + "; choose one before importing");
            }
        }
        return mapping;
    }

    private static void validateMapping(Map<String, String> mapping) {
        if (!mapping.containsKey("postedDate")) {
            throw new IllegalArgumentException("No transaction date column found");
        }
        if (!mapping.containsKey("merchant") && !mapping.containsKey("description")) {
            throw new IllegalArgumentException("No merchant or description column found");
        }
        if (!mapping.containsKey("amount") && !mapping.containsKey("debit") && !mapping.containsKey("credit")) {
            throw new IllegalArgumentException("No amount, debit, or credit column found");
        }
        if (mapping.containsKey("amount") && (mapping.containsKey("debit") || mapping.containsKey("credit"))) {
            throw new IllegalArgumentException("Both signed amount and debit/credit columns found; choose one format");
        }
    }

    private static void applyOverrides(Map<String, String> mapping, List<String> headers,
                                       Map<String, String> overrides) {
        for (var entry : overrides.entrySet()) {
            if (!FIELDS.contains(entry.getKey())) {
                throw new IllegalArgumentException("Unknown mapping field: " + entry.getKey());
            }
            if (entry.getValue() == null || entry.getValue().isBlank()) {
                mapping.remove(entry.getKey());
                continue;
            }
            if (!headers.contains(entry.getValue())) {
                throw new IllegalArgumentException("CSV header not found: " + entry.getValue());
            }
            mapping.put(entry.getKey(), entry.getValue());
        }
        if (mapping.values().stream().distinct().count() != mapping.size()) {
            throw new IllegalArgumentException("One CSV column cannot map to multiple fields");
        }
    }

    private static PreviewRow parseRow(CSVRecord record, Map<String, String> mapping, long rowNumber,
                                       AmountConvention amountConvention, CsvDateFormat dateFormat) {
        LocalDate date = parseDate(value(record, mapping, "postedDate"), dateFormat);
        String merchant = value(record, mapping, "merchant");
        String description = value(record, mapping, "description");
        if (merchant.isBlank()) merchant = description;
        if (description.isBlank()) description = merchant;
        if (merchant.isBlank()) throw new IllegalArgumentException("Merchant and description are blank");

        Amount amount = parseAmount(record, mapping, amountConvention);
        String categoryValue = value(record, mapping, "category");
        TransactionCategory category;
        try {
            category = categoryValue.isBlank() ? TransactionCategory.OTHER
                    : TransactionCategory.valueOf(categoryValue.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unknown category: " + categoryValue);
        }
        String currency = value(record, mapping, "currency");
        if (currency.isBlank()) currency = "USD";
        if (!currency.equalsIgnoreCase("USD")) {
            throw new IllegalArgumentException("Only USD is supported");
        }
        return new PreviewRow(rowNumber, value(record, mapping, "externalId"), date,
                merchant, description, amount.cents(), amount.direction(), category, "USD");
    }

    private static Amount parseAmount(CSVRecord record, Map<String, String> mapping, AmountConvention convention) {
        if (mapping.containsKey("amount")) {
            long signedCents = dollarsToCents(value(record, mapping, "amount"));
            if (signedCents == 0) throw new IllegalArgumentException("Amount must not be zero");
            if (signedCents == Long.MIN_VALUE) throw new IllegalArgumentException("Amount is too large");
            long absoluteCents = signedCents < 0 ? Math.negateExact(signedCents) : signedCents;
            boolean isDebit = (signedCents < 0) == (convention == AmountConvention.NEGATIVE_DEBIT);
            return new Amount(absoluteCents, isDebit
                    ? TransactionDirection.DEBIT : TransactionDirection.CREDIT);
        }
        long debit = dollarsToCents(value(record, mapping, "debit"));
        long credit = dollarsToCents(value(record, mapping, "credit"));
        if (debit < 0 || credit < 0 || (debit == 0) == (credit == 0)) {
            throw new IllegalArgumentException("Exactly one positive Debit or Credit value is required");
        }
        return debit > 0 ? new Amount(debit, TransactionDirection.DEBIT)
                : new Amount(credit, TransactionDirection.CREDIT);
    }

    private static long dollarsToCents(String raw) {
        if (raw.isBlank()) return 0;
        try {
            return new BigDecimal(raw.replace("$", "").replace(",", "").trim())
                    .movePointRight(2).longValueExact();
        } catch (NumberFormatException | ArithmeticException exception) {
            throw new IllegalArgumentException("Invalid dollar amount: " + raw);
        }
    }

    private static LocalDate parseDate(String raw, CsvDateFormat format) {
        try {
            if (format == CsvDateFormat.US) return LocalDate.parse(raw, US_DATE);
            return LocalDate.parse(raw);
        } catch (DateTimeParseException ignored) {
            if (format != CsvDateFormat.AUTO) throw new IllegalArgumentException("Invalid date: " + raw);
            try {
                return LocalDate.parse(raw, US_DATE);
            } catch (DateTimeParseException exception) {
                throw new IllegalArgumentException("Invalid date: " + raw);
            }
        }
    }

    private static String value(CSVRecord record, Map<String, String> mapping, String field) {
        String header = mapping.get(field);
        return header == null ? "" : record.get(header).trim();
    }

    private static Map<String, String> aliases() {
        Map<String, String> aliases = new HashMap<>();
        add(aliases, "postedDate", "posted_date", "posted on", "posting date", "transaction date", "date");
        add(aliases, "merchant", "merchant", "payee", "name");
        add(aliases, "description", "description", "memo", "details");
        add(aliases, "amount", "amount", "transaction amount");
        add(aliases, "debit", "debit", "withdrawal", "money out");
        add(aliases, "credit", "credit", "deposit", "money in");
        add(aliases, "externalId", "external_id", "transaction id", "reference number");
        add(aliases, "category", "category");
        add(aliases, "currency", "currency");
        return Map.copyOf(aliases);
    }

    private static void add(Map<String, String> aliases, String field, String... headers) {
        for (String header : headers) {
            aliases.put(header.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT), field);
        }
    }

    private record Amount(long cents, TransactionDirection direction) { }

    public record PreviewResponse(List<String> headers, Map<String, String> mapping, List<String> assumptions,
                                  List<PreviewRow> rows, List<RowError> errors) { }

    public record PreviewRow(long rowNumber, String externalId, LocalDate postedDate, String merchant,
                             String description, long amountCents, TransactionDirection direction,
                             TransactionCategory category, String currency) { }

    public record RowError(long rowNumber, String message) { }

    public enum AmountConvention { NEGATIVE_DEBIT, POSITIVE_DEBIT }

    public enum CsvDateFormat { AUTO, ISO, US }
}
