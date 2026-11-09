package dev.prashant.finance.transaction.importing;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/transactions/imports")
public class CsvPreviewController {

    private final CsvImportService importService;

    public CsvPreviewController(CsvImportService importService) {
        this.importService = importService;
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CsvImportService.ImportPreview preview(@RequestPart("file") MultipartFile file,
                                                   @RequestParam Map<String, String> form) {
        try {
            return importService.preview(file, require(form, "sourceKey"), overrides(form),
                    convention(form), dateFormat(form));
        } catch (IOException exception) {
            throw new IllegalArgumentException("CSV file could not be parsed", exception);
        }
    }

    @PostMapping(value = "/confirm", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CsvImportService.ImportResult confirm(@RequestPart("file") MultipartFile file,
                                                  @RequestParam Map<String, String> form) {
        try {
            return importService.confirm(file, require(form, "sourceKey"), require(form, "previewToken"),
                    overrides(form), convention(form), dateFormat(form));
        } catch (IOException exception) {
            throw new IllegalArgumentException("CSV file could not be parsed", exception);
        }
    }

    private static String require(Map<String, String> form, String key) {
        String value = form.get(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException(key + " is required");
        return value;
    }

    private static Map<String, String> overrides(Map<String, String> form) {
        Map<String, String> result = new HashMap<>(form);
        result.keySet().removeAll(java.util.Set.of("file", "sourceKey", "previewToken", "amountConvention", "dateFormat"));
        return result;
    }

    private static CsvPreviewService.AmountConvention convention(Map<String, String> form) {
        String value = form.get("amountConvention");
        return value == null || value.isBlank() ? null : CsvPreviewService.AmountConvention.valueOf(value);
    }

    private static CsvPreviewService.CsvDateFormat dateFormat(Map<String, String> form) {
        String value = form.get("dateFormat");
        return value == null || value.isBlank() ? null : CsvPreviewService.CsvDateFormat.valueOf(value);
    }
}
