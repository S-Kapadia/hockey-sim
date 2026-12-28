package com.hockeysim.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import com.hockeysim.engine.storage.StorageException;
import org.springframework.http.HttpStatus;

class ApiExceptionHandlerTest {
    @Test
    void exposesStorageFailureDetailsForTheStatsPage() {
        var response = new ApiExceptionHandler().storage(
            new StorageException("failed to load skater season stats", new java.sql.SQLException("no such column: goals")));
        assertEquals(500, response.getStatusCode().value());
        @SuppressWarnings("unchecked")
        var error = (java.util.Map<String, String>) response.getBody().get("error");
        assertEquals("STORAGE_ERROR", error.get("code"));
        assertEquals("failed to load skater season stats: no such column: goals", error.get("message"));
    }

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
