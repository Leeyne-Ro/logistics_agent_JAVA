package com.leeyne.logistics.dto.request;

import com.leeyne.logistics.dto.request.vehicle.VehicleCreateRequest;
import com.leeyne.logistics.dto.request.vehicle.VehicleUpdateRequest;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class VehicleRequestValidationTest {
    @Test
    void validCreateRequestCanBeValidatedWithoutConstraintTypeErrors() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var request = new VehicleCreateRequest("AB12345", 1L,
                    new BigDecimal("1500.000"), new BigDecimal("8.500000"), "test");
            assertTrue(factory.getValidator().validate(request).isEmpty());
        }
    }
    @Test
    void updateRejectsNonPositiveCapacityAndVersion() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var request = new VehicleUpdateRequest("AB12345",BigDecimal.ZERO,BigDecimal.ONE,null,0);
            var fields=factory.getValidator().validate(request).stream()
                    .map(v -> v.getPropertyPath().toString()).toList();
            assertTrue(fields.contains("capacityWeightKg")); assertTrue(fields.contains("version"));
        }
    }
}
