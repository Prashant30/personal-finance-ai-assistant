package dev.prashant.finance.transaction.importing;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Repository
public class CsvMappingProfileRepository {

    private final JdbcClient jdbcClient;

    public CsvMappingProfileRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Optional<Profile> find(String sourceKey, String headerSignature) {
        var metadata = jdbcClient.sql("""
                        SELECT amount_convention, date_format
                        FROM csv_mapping_profiles
                        WHERE source_key = :sourceKey AND header_signature = :signature
                        """)
                .param("sourceKey", sourceKey)
                .param("signature", headerSignature)
                .query((rs, rowNum) -> new Metadata(
                        CsvPreviewService.AmountConvention.valueOf(rs.getString("amount_convention")),
                        CsvPreviewService.CsvDateFormat.valueOf(rs.getString("date_format"))))
                .optional();
        if (metadata.isEmpty()) return Optional.empty();

        Map<String, String> mapping = new LinkedHashMap<>();
        jdbcClient.sql("""
                        SELECT field_name, header_name
                        FROM csv_mapping_profile_fields
                        WHERE source_key = :sourceKey AND header_signature = :signature
                        ORDER BY field_name
                        """)
                .param("sourceKey", sourceKey)
                .param("signature", headerSignature)
                .query((rs, rowNum) -> Map.entry(rs.getString("field_name"), rs.getString("header_name")))
                .list()
                .forEach(entry -> mapping.put(entry.getKey(), entry.getValue()));
        return Optional.of(new Profile(Map.copyOf(mapping), metadata.get().amountConvention(), metadata.get().dateFormat()));
    }

    public void save(String sourceKey, String headerSignature, Profile profile) {
        jdbcClient.sql("""
                        INSERT INTO csv_mapping_profiles
                            (source_key, header_signature, amount_convention, date_format)
                        VALUES (:sourceKey, :signature, :amountConvention, :dateFormat)
                        ON CONFLICT (source_key, header_signature) DO UPDATE SET
                            amount_convention = excluded.amount_convention,
                            date_format = excluded.date_format,
                            updated_at = CURRENT_TIMESTAMP
                        """)
                .param("sourceKey", sourceKey)
                .param("signature", headerSignature)
                .param("amountConvention", profile.amountConvention().name())
                .param("dateFormat", profile.dateFormat().name())
                .update();
        jdbcClient.sql("""
                        DELETE FROM csv_mapping_profile_fields
                        WHERE source_key = :sourceKey AND header_signature = :signature
                        """)
                .param("sourceKey", sourceKey)
                .param("signature", headerSignature)
                .update();
        profile.mapping().forEach((field, header) -> jdbcClient.sql("""
                        INSERT INTO csv_mapping_profile_fields
                            (source_key, header_signature, field_name, header_name)
                        VALUES (:sourceKey, :signature, :field, :header)
                        """)
                .param("sourceKey", sourceKey)
                .param("signature", headerSignature)
                .param("field", field)
                .param("header", header)
                .update());
    }

    public record Profile(Map<String, String> mapping, CsvPreviewService.AmountConvention amountConvention,
                          CsvPreviewService.CsvDateFormat dateFormat) { }

    private record Metadata(CsvPreviewService.AmountConvention amountConvention,
                            CsvPreviewService.CsvDateFormat dateFormat) { }
}
