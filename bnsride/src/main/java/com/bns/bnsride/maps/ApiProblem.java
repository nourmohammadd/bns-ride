package com.bns.bnsride.maps;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/** An error that becomes the app's usual {"error": "...", "code": "..."} JSON response. */
public class ApiProblem extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiProblem(HttpStatus status, String message) {
        this(status, message, null);
    }

    public ApiProblem(HttpStatus status, String message, String code) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public ResponseEntity<Map<String, Object>> toResponse() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", getMessage());
        if (code != null) body.put("code", code);
        return ResponseEntity.status(status).body(body);
    }
}
