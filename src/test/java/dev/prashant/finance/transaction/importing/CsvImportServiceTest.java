package dev.prashant.finance.transaction.importing;

import dev.prashant.finance.analytics.AnalyticsRepository;
import dev.prashant.finance.transaction.TransactionRepository;
import dev.prashant.finance.transaction.TransactionSourceRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvImportServiceTest {

    @TempDir
    Path temporaryDirectory;

    private CsvImportService service;
    private TransactionRepository transactions;
    private AnalyticsRepository analytics;
    private TransactionSourceRepository sources;

    @BeforeEach
    void setUp() {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:" + temporaryDirectory.resolve("import-test.db"));
        Flyway.configure().dataSource(dataSource).load().migrate();
        JdbcClient jdbc = JdbcClient.create(dataSource);
        transactions = new TransactionRepository(jdbc);
        analytics = new AnalyticsRepository(jdbc);
        sources = new TransactionSourceRepository(jdbc);
        sources.create("bank-a", "Fictional Bank A");
        service = new CsvImportService(new CsvPreviewService(),
                new CsvMappingProfileRepository(jdbc), transactions, sources);
    }

    @Test
    void importsConfirmedRowsThenReusesProfileAndBlocksDuplicateUpload() throws IOException {
        var file = fixture("fictional-signed-amount.csv");
        var preview = service.preview(file, "bank-a", Map.of(), null, null);
        assertThat(preview.matchedProfile()).isFalse();
        assertThat(preview.duplicates()).isEmpty();

        var result = service.confirm(file, "bank-a", preview.previewToken(), Map.of(), null, null);
        assertThat(result.importedRows()).isEqualTo(3);
        assertThat(transactions.count("bank-a")).isEqualTo(3);
        assertThat(transactions.count("demo")).isZero();
        assertThat(analytics.totalSpending(LocalDate.parse("2026-10-01"),
                LocalDate.parse("2026-10-31"), null, "bank-a")).isEqualTo(7_750);
        assertThat(analytics.totalSpending(LocalDate.parse("2026-10-01"),
                LocalDate.parse("2026-10-31"), null, "demo")).isZero();

        var again = service.preview(file, "bank-a", Map.of(), null, null);
        assertThat(again.matchedProfile()).isTrue();
        assertThat(again.duplicates()).hasSize(3);
        assertThatThrownBy(() -> service.confirm(file, "bank-a", again.previewToken(), Map.of(), null, null))
                .isInstanceOf(ImportConflictException.class);
        assertThat(transactions.count("bank-a")).isEqualTo(3);
    }

    @Test
    void remembersManualMappingForUnknownHeadersWithoutAnExternalId() throws IOException {
        var file = csv("When,Where,Value\n2026-10-03,Coffee Shop,-10.25\n");
        var overrides = Map.of("postedDate", "When", "merchant", "Where", "amount", "Value");
        var preview = service.preview(file, "bank-a", overrides, null, null);
        service.confirm(file, "bank-a", preview.previewToken(), overrides, null, null);

        var reused = service.preview(file, "bank-a", Map.of(), null, null);
        assertThat(reused.matchedProfile()).isTrue();
        assertThat(reused.parsed().rows()).hasSize(1);
        assertThat(reused.duplicates()).hasSize(1);
        assertThat(transactions.count("bank-a")).isEqualTo(1);
    }

    @Test
    void allowsSameExternalIdsInSeparateSources() throws IOException {
        sources.create("bank-b", "Fictional Bank B");
        var file = fixture("fictional-signed-amount.csv");
        for (String sourceKey : new String[] {"bank-a", "bank-b"}) {
            var preview = service.preview(file, sourceKey, Map.of(), null, null);
            service.confirm(file, sourceKey, preview.previewToken(), Map.of(), null, null);
        }

        assertThat(transactions.count("bank-a")).isEqualTo(3);
        assertThat(transactions.count("bank-b")).isEqualTo(3);
    }

    @Test
    void flagsMatchingTransactionsEvenWhenBankIdsDiffer() throws IOException {
        var first = csv("Date,Merchant,Amount,Transaction ID\n2026-10-03,Coffee Shop,-10.25,ID-A\n");
        var second = csv("Date,Merchant,Amount,Transaction ID\n2026-10-03,Coffee Shop,-10.25,ID-B\n");
        var firstPreview = service.preview(first, "bank-a", Map.of(), null, null);
        service.confirm(first, "bank-a", firstPreview.previewToken(), Map.of(), null, null);

        var secondPreview = service.preview(second, "bank-a", Map.of(), null, null);
        assertThat(secondPreview.duplicates()).hasSize(1);
        assertThat(transactions.count("bank-a")).isEqualTo(1);
    }

    @Test
    void blocksEntireImportWhenOneRowIsInvalid() throws IOException {
        var file = csv("Date,Description,Debit,Credit\n2026-10-03,Coffee,5.00,\n2026-10-04,Transfer,5.00,5.00\n");
        var preview = service.preview(file, "bank-a", Map.of(), null, null);
        assertThat(preview.parsed().errors()).hasSize(1);

        assertThatThrownBy(() -> service.confirm(file, "bank-a", preview.previewToken(), Map.of(), null, null))
                .isInstanceOf(ImportConflictException.class);
        assertThat(transactions.count("bank-a")).isZero();
    }

    @Test
    void supportsPositiveDebitConventionAndRejectsChangedPreview() throws IOException {
        var file = csv("Date,Merchant,Amount\n2026-10-03,Coffee Shop,10.25\n");
        var preview = service.preview(file, "bank-a", Map.of(),
                CsvPreviewService.AmountConvention.POSITIVE_DEBIT, null);
        assertThat(preview.parsed().rows().getFirst().direction().name()).isEqualTo("DEBIT");

        assertThatThrownBy(() -> service.confirm(file, "bank-a", preview.previewToken(), Map.of(),
                CsvPreviewService.AmountConvention.NEGATIVE_DEBIT, null))
                .isInstanceOf(ImportConflictException.class);
        assertThat(transactions.count("bank-a")).isZero();

        service.confirm(file, "bank-a", preview.previewToken(), Map.of(),
                CsvPreviewService.AmountConvention.POSITIVE_DEBIT, null);
        var reused = service.preview(file, "bank-a", Map.of(), null, null);
        assertThat(reused.matchedProfile()).isTrue();
        assertThat(reused.amountConvention()).isEqualTo(CsvPreviewService.AmountConvention.POSITIVE_DEBIT);
    }

    private static MockMultipartFile fixture(String name) throws IOException {
        try (InputStream stream = CsvImportServiceTest.class.getResourceAsStream("/imports/" + name)) {
            if (stream == null) throw new IllegalStateException("Missing fixture: " + name);
            return new MockMultipartFile("file", name, "text/csv", stream);
        }
    }

    private static MockMultipartFile csv(String content) {
        return new MockMultipartFile("file", "fictional.csv", "text/csv", content.getBytes());
    }
}
