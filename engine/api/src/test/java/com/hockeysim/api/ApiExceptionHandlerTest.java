package com.hockeysim.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ApiExceptionHandlerTest {
    @Test
    void incompatibleSaveReturnsConflictAndVisibleMessage() {
        var response = new ApiExceptionHandler().incompatible(
            new SaveIncompatibleException("This save could not be upgraded.", new IllegalStateException("bad schema")));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        @SuppressWarnings("unchecked")
        var error = (java.util.Map<String, String>) response.getBody().get("error");
        assertEquals("SAVE_INCOMPATIBLE", error.get("code"));
        assertEquals("This save could not be upgraded.", error.get("message"));
    }
}
