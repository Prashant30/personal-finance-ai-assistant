package dev.prashant.finance.transaction;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class TransactionSourceRepository {

    private final JdbcClient jdbcClient;

    public TransactionSourceRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<TransactionSource> findAll() {
        return jdbcClient.sql("SELECT source_key, display_name FROM transaction_sources ORDER BY source_key")
                .query((rs, rowNum) -> new TransactionSource(
                        rs.getString("source_key"), rs.getString("display_name")))
                .list();
    }

    public boolean exists(String sourceKey) {
        return jdbcClient.sql("SELECT count(*) FROM transaction_sources WHERE source_key = :sourceKey")
                .param("sourceKey", sourceKey)
                .query(Long.class).single() > 0;
    }

    public void requireImportSource(String sourceKey) {
        if ("demo".equals(sourceKey)) {
            throw new IllegalArgumentException("Choose a separate source for CSV imports");
        }
        if (!exists(sourceKey)) {
            throw new IllegalArgumentException("Unknown transaction source: " + sourceKey);
        }
    }

    public void requireSource(String sourceKey) {
        if (!exists(sourceKey)) {
            throw new IllegalArgumentException("Unknown transaction source: " + sourceKey);
        }
    }

    public void create(String sourceKey, String displayName) {
        if (sourceKey == null || !sourceKey.matches("[a-z][a-z0-9-]{1,39}") || "demo".equals(sourceKey)) {
            throw new IllegalArgumentException("sourceKey must be 2–40 lowercase letters, digits, or hyphens and cannot be demo");
        }
        if (displayName == null || displayName.isBlank() || displayName.length() > 80) {
            throw new IllegalArgumentException("displayName must be 1–80 characters");
        }
        if (exists(sourceKey)) {
            throw new IllegalArgumentException("Source already exists: " + sourceKey);
        }
        jdbcClient.sql("INSERT INTO transaction_sources (source_key, display_name) VALUES (:sourceKey, :displayName)")
                .param("sourceKey", sourceKey)
                .param("displayName", displayName.trim())
                .update();
    }

    public record TransactionSource(String sourceKey, String displayName) { }
}
