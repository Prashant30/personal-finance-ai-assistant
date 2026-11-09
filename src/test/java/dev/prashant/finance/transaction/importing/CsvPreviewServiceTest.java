package dev.prashant.finance.transaction.importing;

import dev.prashant.finance.transaction.TransactionCategory;
import dev.prashant.finance.transaction.TransactionDirection;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvPreviewServiceTest {

    private final CsvPreviewService service = new CsvPreviewService();

    @Test
    void previewsSignedAmountBankFile() throws IOException {
        var preview = service.preview(fixture("fictional-signed-amount.csv"));

        assertThat(preview.mapping()).containsEntry("postedDate", "Transaction Date")
                .containsEntry("amount", "Amount");
        assertThat(preview.rows()).hasSize(3);
        assertThat(preview.errors()).isEmpty();
        assertThat(preview.rows().getFirst().merchant()).isEqualTo("Corner Cafe, Downtown");
        assertThat(preview.rows().getFirst().amountCents()).isEqualTo(1250);
        assertThat(preview.rows().getFirst().direction()).isEqualTo(TransactionDirection.DEBIT);
        assertThat(preview.rows().getFirst().category()).isEqualTo(TransactionCategory.OTHER);
        assertThat(preview.rows().get(1).direction()).isEqualTo(TransactionDirection.CREDIT);
    }

    @Test
    void previewsSeparateDebitAndCreditBankFile() throws IOException {
        var preview = service.preview(fixture("fictional-debit-credit.csv"));

        assertThat(preview.mapping()).containsEntry("debit", "Debit")
                .containsEntry("credit", "Credit");
        assertThat(preview.rows()).hasSize(3);
        assertThat(preview.errors()).isEmpty();
        assertThat(preview.rows().getFirst().amountCents()).isEqualTo(1250);
        assertThat(preview.rows().getFirst().direction()).isEqualTo(TransactionDirection.DEBIT);
        assertThat(preview.rows().get(1).direction()).isEqualTo(TransactionDirection.CREDIT);
    }

    @Test
    void reportsInvalidRowsWithoutSavingAnything() throws IOException {
        var file = new MockMultipartFile("file", "bad.csv", "text/csv", """
                Date,Description,Debit,Credit
                10/03/2026,Coffee,5.00,
                10/04/2026,Transfer,5.00,5.00
                """.getBytes());

        var preview = service.preview(file);

        assertThat(preview.rows()).hasSize(1);
        assertThat(preview.errors()).hasSize(1);
        assertThat(preview.errors().getFirst().rowNumber()).isEqualTo(3);
    }

    @Test
    void rejectsUnknownRequiredColumns() {
        var file = new MockMultipartFile("file", "unknown.csv", "text/csv", """
                When,Where,Value
                today,shop,10
                """.getBytes());

        assertThatThrownBy(() -> service.preview(file))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("date column");
    }

    @Test
    void previewsUnknownHeadersWithUserMapping() throws IOException {
        var file = new MockMultipartFile("file", "unknown.csv", "text/csv", """
                When,Where,Value
                2026-10-03,Coffee Shop,-10.25
                """.getBytes());

        var preview = service.preview(file, Map.of(
                "postedDate", "When", "merchant", "Where", "amount", "Value"));

        assertThat(preview.rows()).hasSize(1);
        assertThat(preview.rows().getFirst().amountCents()).isEqualTo(1025);
        assertThat(preview.rows().getFirst().direction()).isEqualTo(TransactionDirection.DEBIT);
    }

    private static MockMultipartFile fixture(String name) throws IOException {
        try (InputStream stream = CsvPreviewServiceTest.class.getResourceAsStream("/imports/" + name)) {
            if (stream == null) throw new IllegalStateException("Missing fixture: " + name);
            return new MockMultipartFile("file", name, "text/csv", stream);
        }
    }
}
