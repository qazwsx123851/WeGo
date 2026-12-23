package com.wego.service;

import com.wego.testsupport.TestPermissions;
import com.wego.config.SupabaseProperties;
import com.wego.domain.permission.PermissionChecker;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ValidationException;
import com.wego.service.external.StorageClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("CoverImageService: the picture at the top of a trip")
class CoverImageServiceTest {

    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D};
    private static final String PUBLIC = "https://x.supabase.co/storage/v1/object/public/covers/";

    @Mock
    private StorageClient storageClient;

    @Mock
    private StorageCleanup storageCleanup;

    @Mock
    private SupabaseProperties supabaseProperties;

    @Mock
    private PermissionChecker permissionChecker;

    @InjectMocks
    private CoverImageService covers;

    private final UUID tripId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        TestPermissions.enforce(permissionChecker);
        lenient().when(supabaseProperties.getCoverImageBucket()).thenReturn("covers");
    }

    private static MultipartFile picture(String name, String type) {
        return new MockMultipartFile("coverImage", name, type, PNG);
    }

    private static void assertRefused(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ValidationException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Nested
    @DisplayName("check: may this file be a cover")
    class Check {

        @Test
        @DisplayName("a PNG that is one - yes")
        void png() {
            assertThatCode(() -> covers.check(picture("cover.png", "image/png"))).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("no file, or one with nothing in it - EMPTY_FILE")
        void empty() {
            assertRefused(() -> covers.check(null), "EMPTY_FILE");
            assertRefused(() -> covers.check(new MockMultipartFile("coverImage", "cover.png", "image/png", new byte[0])),
                    "EMPTY_FILE");
        }

        @Test
        @DisplayName("more than 5 MB - FILE_TOO_LARGE; exactly 5 MB is still fine")
        void tooLarge() {
            MultipartFile atTheLimit = mock(MultipartFile.class);
            when(atTheLimit.getSize()).thenReturn(CoverImageService.MAX_BYTES);
            when(atTheLimit.getContentType()).thenReturn("image/heic");
            MultipartFile over = mock(MultipartFile.class);
            when(over.getSize()).thenReturn(CoverImageService.MAX_BYTES + 1);

            // at the limit it gets past the size and is refused for the next reason
            assertRefused(() -> covers.check(atTheLimit), "UNSUPPORTED_FORMAT");
            assertRefused(() -> covers.check(over), "FILE_TOO_LARGE");
        }

        @Test
        @DisplayName("not a JPEG, PNG or WebP by its type, or no type at all - UNSUPPORTED_FORMAT")
        void anotherType() {
            assertRefused(() -> covers.check(picture("cover.gif", "image/gif")), "UNSUPPORTED_FORMAT");
            assertRefused(() -> covers.check(picture("cover.png", null)), "UNSUPPORTED_FORMAT");
        }

        @Test
        @DisplayName("says JPEG, is something else - INVALID_FILE_CONTENT")
        void contentOfAnotherType() {
            assertRefused(() -> covers.check(picture("cover.jpg", "image/jpeg")), "INVALID_FILE_CONTENT");
        }
    }

    @Nested
    @DisplayName("store")
    class Store {

        @ParameterizedTest(name = "{0} is stored as .{1}")
        @CsvSource({"cover.PNG, png", "holiday.photo.webp, webp", "cover, jpg", "cover.exe, jpg", ", jpg"})
        @DisplayName("goes to covers/{tripId}/{random}.{ext}; an extension that is not an image's becomes jpg")
        void path(String fileName, String extension) {
            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(storageClient.uploadFile(eq("covers"), any(), any(), eq("image/png"))).thenReturn(PUBLIC + "somewhere");

            String address = covers.store(tripId, userId, picture(fileName, "image/png"));

            ArgumentCaptor<String> path = ArgumentCaptor.forClass(String.class);
            verify(storageClient).uploadFile(eq("covers"), path.capture(), eq(PNG), eq("image/png"));
            assertThat(path.getValue()).matches("covers/" + tripId + "/[0-9a-f-]{36}\\." + extension);
            assertThat(address).isEqualTo(PUBLIC + "somewhere");
        }

        @Test
        @DisplayName("someone who may not edit the trip - refused, nothing is stored")
        void notAllowed() {
            when(permissionChecker.canEdit(tripId, userId)).thenReturn(false);

            assertThatThrownBy(() -> covers.store(tripId, userId, picture("cover.png", "image/png")))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(storageClient);
        }

        @Test
        @DisplayName("a file that may not be a cover - refused before the permission is even asked")
        void notACover() {
            assertRefused(() -> covers.store(tripId, userId, picture("cover.gif", "image/gif")), "UNSUPPORTED_FORMAT");
            verifyNoInteractions(storageClient, permissionChecker);
        }

        @Test
        @DisplayName("without a trip or a user - a programming error, not a message for the user")
        void withoutATrip() {
            assertThatThrownBy(() -> covers.store(null, userId, picture("cover.png", "image/png")))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> covers.store(tripId, null, picture("cover.png", "image/png")))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("a file that cannot be read once checked - FILE_READ_ERROR")
        void unreadable() throws IOException {
            MultipartFile file = mock(MultipartFile.class);
            when(file.isEmpty()).thenReturn(false);
            when(file.getSize()).thenReturn(12L);
            when(file.getContentType()).thenReturn("image/png");
            when(file.getInputStream()).thenReturn(new java.io.ByteArrayInputStream(PNG));
            when(file.getBytes()).thenThrow(new IOException("gone"));
            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);

            assertRefused(() -> covers.store(tripId, userId, file), "FILE_READ_ERROR");
        }
    }

    @Nested
    @DisplayName("removeAfterCommit")
    class Remove {

        @Test
        @DisplayName("the address of one of our covers - its path is handed to StorageCleanup")
        void ours() {
            covers.removeAfterCommit(tripId, PUBLIC + "covers/" + tripId + "/cover.jpg");

            verify(storageCleanup).removeAfterCommit("covers", List.of("covers/" + tripId + "/cover.jpg"), tripId);
        }

        @Test
        @DisplayName("no address, another site's, another bucket's, outside covers/, or one that climbs out - nothing is removed")
        void notOurs() {
            covers.removeAfterCommit(tripId, null);
            covers.removeAfterCommit(tripId, "");
            covers.removeAfterCommit(tripId, "https://images.example.com/tokyo.jpg");
            covers.removeAfterCommit(tripId, "https://x.supabase.co/storage/v1/object/public/documents/covers/a.jpg");
            covers.removeAfterCommit(tripId, PUBLIC + "other/" + tripId + "/cover.jpg");
            covers.removeAfterCommit(tripId, PUBLIC + "covers/../../documents/secret.pdf");
            covers.removeAfterCommit(tripId, PUBLIC + "covers//cover.jpg");
            covers.removeAfterCommit(tripId, PUBLIC + "/covers/cover.jpg");

            verifyNoInteractions(storageCleanup);
        }
    }
}
