package org.dromara.traffic.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class TrafficApi {
    private TrafficApi() {
    }

    public record Detection(
        @NotBlank @Size(max = 64) String source,
        @NotBlank @Size(max = 100) String eventId,
        @NotBlank @Size(max = 120) String location,
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime occurredAt,
        @Size(max = 20) String plate,
        @DecimalMin("0") @DecimalMax("1") BigDecimal confidence
    ) {
    }

    public record ExternalTask(
        @NotBlank @Size(max = 100) String businessId,
        @Size(max = 20) String originalPlate
    ) {
    }

    public record LinkedTask(
        @NotBlank @Pattern(regexp = "[a-f0-9-]{36}") String taskId,
        @NotBlank @Pattern(regexp = "[a-f0-9-]{36}") String warningId,
        @Size(max = 20) String originalPlate
    ) {
    }

    public record Recognition(
        @NotBlank @Pattern(regexp = "[a-f0-9-]{36}") String taskId,
        @NotBlank @Pattern(regexp = "[a-f0-9-]{36}") String warningId,
        @NotBlank @Pattern(regexp = "RECOGNIZED|UNCONFIRMED|FAILED") String status,
        @Size(max = 20) String plate,
        @DecimalMin("0") @DecimalMax("1") BigDecimal confidence,
        @Size(max = 500) String error
    ) {
    }

    public record AlgorithmResult(String plate, BigDecimal confidence) {
    }

    public record Review(
        @NotNull Long revision,
        @NotBlank @Pattern(regexp = "CONFIRMED|UNCONFIRMED") String decision,
        @Size(max = 20) String plate,
        @NotBlank @Size(max = 250) String reason
    ) {
    }
}
