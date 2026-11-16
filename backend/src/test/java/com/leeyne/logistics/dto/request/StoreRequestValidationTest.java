package com.leeyne.logistics.dto.request;

import com.leeyne.logistics.dto.request.store.StoreCreateRequest;
import com.leeyne.logistics.dto.request.store.StoreUpdateRequest;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class StoreRequestValidationTest {
    @Test void createRemarkMustFitDatabaseLimit200() {
        try(var factory=Validation.buildDefaultValidatorFactory()) {
            var request=new StoreCreateRequest("Store","Address",BigDecimal.ONE,BigDecimal.ONE,null,null,null,"x".repeat(201));
            assertTrue(factory.getValidator().validate(request).stream().anyMatch(v->v.getPropertyPath().toString().equals("remark")));
        }
    }
    @Test void updateRemarkMustFitSameDatabaseLimit200() {
        try(var factory=Validation.buildDefaultValidatorFactory()) {
            var request=new StoreUpdateRequest("Store","Address",BigDecimal.ONE,BigDecimal.ONE,null,null,null,"x".repeat(201),1);
            assertTrue(factory.getValidator().validate(request).stream().anyMatch(v->v.getPropertyPath().toString().equals("remark")));
        }
    }
}
