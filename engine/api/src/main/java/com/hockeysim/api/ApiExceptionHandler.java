package com.hockeysim.api;

import java.util.Map;
import com.hockeysim.engine.storage.StorageException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, Object>> badRequest(IllegalArgumentException exception) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", exception.getMessage());
    }

    @ExceptionHandler(LeagueNotFoundException.class)
    ResponseEntity<Map<String, Object>> notFound(LeagueNotFoundException exception) {
        return error(HttpStatus.NOT_FOUND, "LEAGUE_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(SaveIncompatibleException.class)
    ResponseEntity<Map<String, Object>> incompatible(SaveIncompatibleException exception) {
        return error(HttpStatus.CONFLICT, "SAVE_INCOMPATIBLE", exception.getMessage());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<Map<String, Object>> resourceNotFound(ResourceNotFoundException exception) {
        return error(HttpStatus.NOT_FOUND, exception.code(), exception.getMessage());
    }

    @ExceptionHandler(GameNotCompleteException.class)
    ResponseEntity<Map<String, Object>> gameNotComplete(GameNotCompleteException exception) {
        return error(HttpStatus.CONFLICT, "GAME_NOT_COMPLETE", exception.getMessage());
    }

    @ExceptionHandler(SimulationConflictException.class)
    ResponseEntity<Map<String, Object>> simulationConflict(SimulationConflictException exception) {
        return error(HttpStatus.CONFLICT, "SIMULATION_CONFLICT", exception.getMessage());
    }

    @ExceptionHandler(StorageException.class)
    ResponseEntity<Map<String, Object>> storage(StorageException exception) {
        String detail = exception.getMessage() == null ? "The save could not load its statistics." : exception.getMessage();
        Throwable cause = exception.getCause();
        if (cause != null && cause.getMessage() != null && !cause.getMessage().isBlank()) {
            detail += ": " + cause.getMessage();
        }
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_ERROR", detail);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> internal(Exception exception) {
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "The request could not be completed.");
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of("error", Map.of("code", code, "message", message)));
    }
}
