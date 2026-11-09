package dev.prashant.finance.transaction;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/sources")
public class TransactionSourceController {

    private final TransactionSourceRepository repository;

    public TransactionSourceController(TransactionSourceRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<TransactionSourceRepository.TransactionSource> list() {
        return repository.findAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionSourceRepository.TransactionSource create(@Valid @RequestBody CreateSourceRequest request) {
        repository.create(request.sourceKey(), request.displayName());
        return new TransactionSourceRepository.TransactionSource(request.sourceKey(), request.displayName().trim());
    }

    public record CreateSourceRequest(@NotBlank String sourceKey, @NotBlank String displayName) { }
}
