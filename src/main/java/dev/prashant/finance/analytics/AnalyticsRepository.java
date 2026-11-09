package dev.prashant.finance.analytics;

import dev.prashant.finance.transaction.TransactionCategory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
public class AnalyticsRepository {

    private final JdbcClient jdbcClient;

    public AnalyticsRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public long totalSpending(LocalDate startDate, LocalDate endDate, TransactionCategory category) {
        return totalSpending(startDate, endDate, category, "demo");
    }

    public long totalSpending(LocalDate startDate, LocalDate endDate, TransactionCategory category, String sourceKey) {
        String categoryClause = category == null ? "" : " AND category = :category";
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("startDate", startDate.toString());
        parameters.put("endDate", endDate.toString());
        parameters.put("sourceKey", sourceKey);
        if (category != null) {
            parameters.put("category", category.name());
        }
        return jdbcClient.sql("""
                        SELECT coalesce(sum(amount_cents), 0)
                        FROM transactions
                        WHERE source_key = :sourceKey
                          AND direction = 'DEBIT'
                          AND posted_date BETWEEN :startDate AND :endDate
                        """ + categoryClause)
                .params(parameters)
                .query(Long.class)
                .single();
    }

    public List<CategoryTotal> categoryBreakdown(LocalDate startDate, LocalDate endDate) {
        return categoryBreakdown(startDate, endDate, "demo");
    }

    public List<CategoryTotal> categoryBreakdown(LocalDate startDate, LocalDate endDate, String sourceKey) {
        return jdbcClient.sql("""
                        SELECT category, sum(amount_cents) AS total_cents
                        FROM transactions
                        WHERE source_key = :sourceKey
                          AND direction = 'DEBIT'
                          AND posted_date BETWEEN :startDate AND :endDate
                        GROUP BY category
                        ORDER BY total_cents DESC, category
                        """)
                .param("startDate", startDate.toString())
                .param("endDate", endDate.toString())
                .param("sourceKey", sourceKey)
                .query((rs, rowNum) -> new CategoryTotal(
                        TransactionCategory.valueOf(rs.getString("category")),
                        rs.getLong("total_cents")))
                .list();
    }

    public List<MerchantTotal> topMerchants(LocalDate startDate, LocalDate endDate, int limit) {
        return topMerchants(startDate, endDate, limit, "demo");
    }

    public List<MerchantTotal> topMerchants(LocalDate startDate, LocalDate endDate, int limit, String sourceKey) {
        return jdbcClient.sql("""
                        SELECT merchant, sum(amount_cents) AS total_cents
                        FROM transactions
                        WHERE source_key = :sourceKey
                          AND direction = 'DEBIT'
                          AND posted_date BETWEEN :startDate AND :endDate
                        GROUP BY merchant
                        ORDER BY total_cents DESC, merchant
                        LIMIT :limit
                        """)
                .param("startDate", startDate.toString())
                .param("endDate", endDate.toString())
                .param("sourceKey", sourceKey)
                .param("limit", limit)
                .query((rs, rowNum) -> new MerchantTotal(
                        rs.getString("merchant"), rs.getLong("total_cents")))
                .list();
    }

    public record CategoryTotal(TransactionCategory category, long totalCents) {
    }

    public record MerchantTotal(String merchant, long totalCents) {
    }
}

