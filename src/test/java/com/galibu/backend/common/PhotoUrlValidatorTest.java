package com.galibu.backend.common;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class PhotoUrlValidatorTest {

    private static final String SMALL_JPEG =
        "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQEBASABAAgAAQ==";

    @Test
    void acceptsHttpsUrlsAndSmallDataUris() {
        assertDoesNotThrow(() -> PhotoUrlValidator.validateSingle(
            "https://firebasestorage.googleapis.com/v0/b/bucket/o/photo.jpg", "Foto"));
        assertDoesNotThrow(() -> PhotoUrlValidator.validateSingle(
            "https://lh3.googleusercontent.com/a/ACg8ocK123=s96-c", "Foto"));
        assertDoesNotThrow(() -> PhotoUrlValidator.validateSingle(SMALL_JPEG, "Foto"));
        assertDoesNotThrow(() -> PhotoUrlValidator.validateSingle(null, "Foto"));
        assertDoesNotThrow(() -> PhotoUrlValidator.validateSingle("  ", "Foto"));
    }

    @Test
    void rejectsUnsafeSchemesAndFormats() {
        assertBad("http://example.com/foto.jpg");
        assertBad("content://media/external/images/media/1");
        assertBad("file:///storage/emulated/0/DCIM/foto.jpg");
        assertBad("javascript:alert(1)");
        assertBad("data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==");
        assertBad("data:image/svg+xml;base64,PHN2Zz48L3N2Zz4=");
        assertBad("/ruta/relativa/foto.jpg");
    }

    @Test
    void rejectsOversizedDataUri() {
        String huge = "data:image/jpeg;base64," + "A".repeat(3_000_001);
        assertBad(huge);
    }

    @Test
    void pipeSeparatedValidatesEachAndCapsCount() {
        assertDoesNotThrow(() -> PhotoUrlValidator.validatePipeSeparated(
            "https://storage.googleapis.com/b/o/1.jpg|https://storage.googleapis.com/b/o/2.jpg", "Fotos"));
        assertBadPipe("https://storage.googleapis.com/b/o/1.jpg|http://example.com/2.jpg");

        String many = IntStream.rangeClosed(1, 31)
            .mapToObj(i -> "https://storage.googleapis.com/b/o/" + i + ".jpg")
            .collect(Collectors.joining("|"));
        assertBadPipe(many);
    }

    private void assertBad(String value) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> PhotoUrlValidator.validateSingle(value, "La foto"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    private void assertBadPipe(String value) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> PhotoUrlValidator.validatePipeSeparated(value, "Las fotos"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }
}
