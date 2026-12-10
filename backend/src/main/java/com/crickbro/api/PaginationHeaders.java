package com.crickbro.api;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;

import java.util.List;

/**
 * Emits standard pagination metadata in HTTP headers so list endpoints preserve JSON array bodies.
 */
public final class PaginationHeaders {

    private PaginationHeaders() {
    }

    public static <T> ResponseEntity<List<T>> ok(Page<T> page) {
        return ResponseEntity.ok()
                .header("X-Page", String.valueOf(page.getNumber()))
                .header("X-Size", String.valueOf(page.getSize()))
                .header("X-Total-Elements", String.valueOf(page.getTotalElements()))
                .header("X-Total-Pages", String.valueOf(page.getTotalPages()))
                .body(page.getContent());
    }
}
