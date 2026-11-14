package com.leeyne.logistics.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.time.OffsetDateTime;
import java.util.List;

public record PlanningSubmitRequest(
        @NotBlank(message = "{validation.required}")
        @Pattern(regexp = "[A-Za-z0-9_-]{1,64}", message = "{planning.requestKey.invalid}")
        String requestKey,

        @NotEmpty(message = "{validation.required}")
        List<@NotNull(message = "{validation.required}")
        @Positive(message = "{validation.number.positive}") Long> taskIds,

        @NotNull(message = "{validation.required}")
        OffsetDateTime plannedDepartureAt,

        @NotEmpty(message = "{validation.required}")
        List<@NotNull(message = "{validation.required}") @Valid VehicleSelection> vehicles
) {
    public record VehicleSelection(
            @NotNull(message = "{validation.required}")
            @Positive(message = "{validation.number.positive}")
            Long vehicleId,

            @NotNull(message = "{validation.required}")
            @Positive(message = "{validation.number.positive}")
            Long driverId,

            @NotNull(message = "{validation.required}")
            OffsetDateTime latestReturnAt
    ) {}
}