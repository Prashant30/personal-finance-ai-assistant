package dev.prashant.finance.transaction;

import dev.prashant.finance.common.PageResponse;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
public class TransactionRepository {

    private static final RowMapper<FinancialTransaction> ROW_MAPPER = TransactionRepository::mapRow;
    private final JdbcClient jdbcClient;

    public TransactionRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public PageResponse<FinancialTransaction> find(TransactionFilter filter) {
        return find(filter, "demo");
    }

    public PageResponse<FinancialTransaction> find(TransactionFilter filter, String sourceKey) {
        StringBuilder where = new StringBuilder(" WHERE source_key = :sourceKey");
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("sourceKey", sourceKey);

        if (filter.startDate() != null) {
            where.append(" AND posted_date >= :startDate");
            parameters.put("startDate", filter.startDate().toString());
        }
        if (filter.endDate() != null) {
            where.append(" AND posted_date <= :endDate");
            parameters.put("endDate", filter.endDate().toString());
        }
        if (filter.category() != null) {
            where.append(" AND category = :category");
            parameters.put("category", filter.category().name());
        }
        if (filter.merchant() != null && !filter.merchant().isBlank()) {
            where.append(" AND lower(merchant) LIKE :merchant");
            parameters.put("merchant", "%" + filter.merchant().trim().toLowerCase() + "%");
        }

        long total = jdbcClient.sql("SELECT count(*) FROM transactions" + where)
                .params(parameters)
                .query(Long.class)
                .single();

        parameters.put("limit", filter.size());
        parameters.put("offset", filter.page() * filter.size());
        List<FinancialTransaction> transactions = jdbcClient.sql("""
                        SELECT id, external_id, posted_date, merchant, description,
                               amount_cents, direction, category, currency
                        FROM transactions
                        """ + where + " ORDER BY posted_date DESC, id DESC LIMIT :limit OFFSET :offset")
                .params(parameters)
                .query(ROW_MAPPER)
                .list();

        return PageResponse.of(transactions, filter.page(), filter.size(), total);
    }

    public long count() {
        return jdbcClient.sql("SELECT count(*) FROM transactions").query(Long.class).single();
    }

    public long count(String sourceKey) {
        return jdbcClient.sql("SELECT count(*) FROM transactions WHERE source_key = :sourceKey")
                .param("sourceKey", sourceKey)
                .query(Long.class).single();
    }

    public void insert(FinancialTransaction transaction) {
        insert(transaction, "demo", true);
    }

    public void insertImported(FinancialTransaction transaction, String sourceKey) {
        insert(transaction, sourceKey, false);
    }

    private void insert(FinancialTransaction transaction, String sourceKey, boolean ignoreDuplicate) {
        String insertVerb = ignoreDuplicate ? "INSERT OR IGNORE" : "INSERT";
        jdbcClient.sql(insertVerb + """
                         INTO transactions
                            (source_key, external_id, posted_date, merchant, description, amount_cents,
                             direction, category, currency)
                        VALUES
                            (:sourceKey, :externalId, :postedDate, :merchant, :description, :amountCents,
                             :direction, :category, :currency)
                        """)
                .param("sourceKey", sourceKey)
                .param("externalId", transaction.externalId())
                .param("postedDate", transaction.postedDate().toString())
                .param("merchant", transaction.merchant())
                .param("description", transaction.description())
                .param("amountCents", transaction.amountCents())
                .param("direction", transaction.direction().name())
                .param("category", transaction.category().name())
                .param("currency", transaction.currency())
                .update();
    }

    public DateRange dateRange() {
        return dateRange("demo");
    }

    public DateRange dateRange(String sourceKey) {
        return jdbcClient.sql("SELECT min(posted_date), max(posted_date) FROM transactions WHERE source_key = :sourceKey")
                .param("sourceKey", sourceKey)
                .query((rs, rowNum) -> new DateRange(
                        rs.getString(1) == null ? null : LocalDate.parse(rs.getString(1)),
                        rs.getString(2) == null ? null : LocalDate.parse(rs.getString(2))))
                .single();
    }

    public boolean existsByExternalId(String sourceKey, String externalId) {
        return jdbcClient.sql("SELECT count(*) FROM transactions WHERE source_key = :sourceKey AND external_id = :externalId")
                .param("sourceKey", sourceKey)
                .param("externalId", externalId)
                .query(Long.class).single() > 0;
    }

    public boolean existsMatching(String sourceKey, FinancialTransaction transaction) {
        return jdbcClient.sql("""
                        SELECT count(*) FROM transactions
                        WHERE source_key = :sourceKey
                          AND posted_date = :postedDate
                          AND merchant = :merchant
                          AND description = :description
                          AND amount_cents = :amountCents
                          AND direction = :direction
                        """)
                .param("sourceKey", sourceKey)
                .param("postedDate", transaction.postedDate().toString())
                .param("merchant", transaction.merchant())
                .param("description", transaction.description())
                .param("amountCents", transaction.amountCents())
                .param("direction", transaction.direction().name())
                .query(Long.class).single() > 0;
    }

    private static FinancialTransaction mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new FinancialTransaction(
                rs.getLong("id"),
                rs.getString("external_id"),
                LocalDate.parse(rs.getString("posted_date")),
                rs.getString("merchant"),
                rs.getString("description"),
                rs.getLong("amount_cents"),
                TransactionDirection.valueOf(rs.getString("direction")),
                TransactionCategory.valueOf(rs.getString("category")),
                rs.getString("currency"));
    }

    public record DateRange(LocalDate startDate, LocalDate endDate) {
    }
}

