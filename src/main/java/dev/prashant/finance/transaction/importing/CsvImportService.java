package dev.prashant.finance.transaction.importing;

import dev.prashant.finance.transaction.FinancialTransaction;
import dev.prashant.finance.transaction.TransactionRepository;
import dev.prashant.finance.transaction.TransactionSourceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Service
public class CsvImportService {

    private final CsvPreviewService previewService;
    private final CsvMappingProfileRepository profileRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionSourceRepository sourceRepository;

    public CsvImportService(CsvPreviewService previewService, CsvMappingProfileRepository profileRepository,
                            TransactionRepository transactionRepository, TransactionSourceRepository sourceRepository) {
        this.previewService = previewService;
        this.profileRepository = profileRepository;
        this.transactionRepository = transactionRepository;
        this.sourceRepository = sourceRepository;
    }

    public ImportPreview preview(MultipartFile file, String sourceKey, Map<String, String> overrides,
                                 CsvPreviewService.AmountConvention requestedConvention,
                                 CsvPreviewService.CsvDateFormat requestedDateFormat) throws IOException {
        sourceRepository.requireImportSource(sourceKey);
        List<String> headers = previewService.headers(file);
        String signature = hash(String.join("\u001f", headers.stream().sorted().toList())
                .getBytes(StandardCharsets.UTF_8));
        var saved = profileRepository.find(sourceKey, signature);
        Map<String, String> mapping = new TreeMap<>(saved.map(CsvMappingProfileRepository.Profile::mapping)
                .orElse(Map.of()));
        mapping.putAll(overrides);
        var convention = requestedConvention != null ? requestedConvention
                : saved.map(CsvMappingProfileRepository.Profile::amountConvention)
                .orElse(CsvPreviewService.AmountConvention.NEGATIVE_DEBIT);
        var dateFormat = requestedDateFormat != null ? requestedDateFormat
                : saved.map(CsvMappingProfileRepository.Profile::dateFormat)
                .orElse(CsvPreviewService.CsvDateFormat.AUTO);

        var parsed = previewService.preview(file, mapping, convention, dateFormat);
        List<DuplicateCandidate> duplicates = findDuplicates(sourceKey, parsed.rows());
        String token = previewToken(file, sourceKey, parsed.mapping(), convention, dateFormat);
        return new ImportPreview(sourceKey, saved.isPresent(), signature, convention, dateFormat,
                token, parsed, duplicates);
    }

    @Transactional
    public ImportResult confirm(MultipartFile file, String sourceKey, String expectedToken,
                                Map<String, String> overrides,
                                CsvPreviewService.AmountConvention requestedConvention,
                                CsvPreviewService.CsvDateFormat requestedDateFormat) throws IOException {
        if (expectedToken == null || expectedToken.isBlank()) {
            throw new IllegalArgumentException("previewToken is required; preview the file before confirming");
        }
        ImportPreview preview = preview(file, sourceKey, overrides, requestedConvention, requestedDateFormat);
        if (!preview.previewToken().equals(expectedToken)) {
            throw new ImportConflictException("File or mapping changed since preview; preview again");
        }
        if (!preview.parsed().errors().isEmpty() || !preview.duplicates().isEmpty()) {
            throw new ImportConflictException("Import blocked: " + preview.parsed().errors().size()
                    + " invalid rows and " + preview.duplicates().size() + " possible duplicates");
        }

        for (var row : preview.parsed().rows()) {
            transactionRepository.insertImported(transaction(row, resolvedExternalId(row)), sourceKey);
        }
        profileRepository.save(sourceKey, preview.headerSignature(), new CsvMappingProfileRepository.Profile(
                Map.copyOf(preview.parsed().mapping()), preview.amountConvention(), preview.dateFormat()));
        return new ImportResult(sourceKey, preview.parsed().rows().size(), true);
    }

    private List<DuplicateCandidate> findDuplicates(String sourceKey, List<CsvPreviewService.PreviewRow> rows) {
        List<DuplicateCandidate> duplicates = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        Set<String> seenContents = new HashSet<>();
        for (var row : rows) {
            String externalId = resolvedExternalId(row);
            String content = contentFingerprint(row);
            if (!seenIds.add(externalId) || !seenContents.add(content)) {
                duplicates.add(new DuplicateCandidate(row.rowNumber(), externalId, "Repeated within this CSV"));
            } else if (transactionRepository.existsByExternalId(sourceKey, externalId)
                    || transactionRepository.existsMatching(sourceKey, transaction(row, externalId))) {
                duplicates.add(new DuplicateCandidate(row.rowNumber(), externalId, "Already exists in this source"));
            }
        }
        return duplicates;
    }

    private static String resolvedExternalId(CsvPreviewService.PreviewRow row) {
        if (!row.externalId().isBlank()) return row.externalId();
        return "FP-" + contentFingerprint(row);
    }

    private static String contentFingerprint(CsvPreviewService.PreviewRow row) {
        return hash((row.postedDate() + "\u001f" + row.merchant() + "\u001f"
                + row.description() + "\u001f" + row.amountCents() + "\u001f" + row.direction())
                .getBytes(StandardCharsets.UTF_8));
    }

    private static FinancialTransaction transaction(CsvPreviewService.PreviewRow row, String externalId) {
        return new FinancialTransaction(0, externalId, row.postedDate(), row.merchant(), row.description(),
                row.amountCents(), row.direction(), row.category(), row.currency());
    }

    private static String previewToken(MultipartFile file, String sourceKey, Map<String, String> mapping,
                                       CsvPreviewService.AmountConvention convention,
                                       CsvPreviewService.CsvDateFormat dateFormat) throws IOException {
        MessageDigest digest = sha256();
        digest.update(file.getBytes());
        digest.update((sourceKey + "\u001f" + convention + "\u001f" + dateFormat + "\u001f"
                + new TreeMap<>(mapping)).getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest.digest());
    }

    private static String hash(byte[] bytes) {
        return HexFormat.of().formatHex(sha256().digest(bytes));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public record ImportPreview(String sourceKey, boolean matchedProfile, String headerSignature,
                                CsvPreviewService.AmountConvention amountConvention,
                                CsvPreviewService.CsvDateFormat dateFormat, String previewToken,
                                CsvPreviewService.PreviewResponse parsed,
                                List<DuplicateCandidate> duplicates) { }

    public record DuplicateCandidate(long rowNumber, String externalId, String reason) { }

    public record ImportResult(String sourceKey, int importedRows, boolean profileSaved) { }
}
