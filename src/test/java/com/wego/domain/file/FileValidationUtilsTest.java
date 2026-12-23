package com.wego.domain.file;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("FileValidationUtils: is the file what its type says")
class FileValidationUtilsTest {

    private static final byte[] PNG = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D);
    private static final byte[] PDF = "%PDF-1.7\n%âãÏÓ".getBytes(StandardCharsets.ISO_8859_1);

    private static byte[] bytes(int... values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    private static MultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "upload", null, content);
    }

    /** A JPEG whose fourth byte, the marker after the start of the image, is the one given. */
    private static byte[] jpeg(int marker) {
        return bytes(0xFF, 0xD8, 0xFF, marker, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1);
    }

    private static byte[] webp() {
        return bytes('R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'E', 'B', 'P');
    }

    @Test
    @DisplayName("a PNG, a PDF and a WebP that are what they say")
    void matches() {
        assertThat(FileValidationUtils.matchesMagicBytes(file(PNG), "image/png")).isTrue();
        assertThat(FileValidationUtils.matchesMagicBytes(file(PDF), "application/pdf")).isTrue();
        assertThat(FileValidationUtils.matchesMagicBytes(file(webp()), "image/webp")).isTrue();
    }

    @ParameterizedTest(name = "FF D8 FF {0}")
    @ValueSource(ints = {0xE0, 0xE1, 0xE2, 0xE8, 0xDB, 0xEE, 0xC0})
    @DisplayName("a JPEG, whatever segment comes first (JFIF, Exif, a camera's raw tables, Adobe)")
    void jpegOfAnyKind(int marker) {
        assertThat(FileValidationUtils.matchesMagicBytes(file(jpeg(marker)), "image/jpeg")).isTrue();
    }

    @Test
    @DisplayName("the content of one type under the name of another - no")
    void contentOfAnotherType() {
        assertThat(FileValidationUtils.matchesMagicBytes(file(PDF), "image/png")).isFalse();
        assertThat(FileValidationUtils.matchesMagicBytes(file(PNG), "image/jpeg")).isFalse();
        assertThat(FileValidationUtils.matchesMagicBytes(file(PNG), "application/pdf")).isFalse();
        assertThat(FileValidationUtils.matchesMagicBytes(file("<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8)),
                "image/png")).isFalse();
    }

    @Test
    @DisplayName("a RIFF file that is not a WebP (a WAV, an AVI) - no")
    void riffButNotWebp() {
        byte[] wav = bytes('R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'A', 'V', 'E');

        assertThat(FileValidationUtils.matchesMagicBytes(file(wav), "image/webp")).isFalse();
        assertThat(FileValidationUtils.matchesMagicBytes(file(bytes('R', 'I', 'F', 'F', 1, 2)), "image/webp")).isFalse();
    }

    @Test
    @DisplayName("a file too short to tell, or with nothing in it - no")
    void tooShort() {
        assertThat(FileValidationUtils.matchesMagicBytes(file(bytes(0x89, 0x50, 0x4E)), "image/png")).isFalse();
        assertThat(FileValidationUtils.matchesMagicBytes(file(new byte[0]), "image/png")).isFalse();
        assertThat(FileValidationUtils.matchesMagicBytes(file(bytes(0x89, 0x50, 0x4E, 0x47)), "image/png")).isFalse();
    }

    @Test
    @DisplayName("a type with no signature on record (HEIC, anything else) is let through: the caller's list of types decides")
    void typesWithoutASignature() {
        assertThat(FileValidationUtils.matchesMagicBytes(file(bytes(1, 2, 3, 4)), "image/heic")).isTrue();
        assertThat(FileValidationUtils.matchesMagicBytes(file(bytes(1, 2, 3, 4)), "text/plain")).isTrue();
    }

    @Test
    @DisplayName("a file that cannot be read - no")
    void unreadable() throws IOException {
        MultipartFile broken = mock(MultipartFile.class);
        when(broken.getInputStream()).thenThrow(new IOException("gone"));

        assertThat(FileValidationUtils.matchesMagicBytes(broken, "image/png")).isFalse();
    }
}
