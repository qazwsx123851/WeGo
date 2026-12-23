package com.wego.service;

import com.wego.config.SupabaseProperties;
import com.wego.domain.file.FileValidationUtils;
import com.wego.domain.permission.PermissionChecker;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ValidationException;
import com.wego.service.external.StorageClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The picture at the top of a trip: what may be one, where it is stored, and how it goes.
 *
 * A cover lives in its own bucket at covers/{tripId}/{random}.{ext}; the trip keeps its
 * public address. Which cover a trip has is the trip's business (TripService); this class
 * only deals with the file.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CoverImageService {

    static final long MAX_BYTES = 5 * 1024 * 1024;
    private static final String FOLDER = "covers/";
    private static final String DEFAULT_EXTENSION = "jpg";
    private static final Set<String> EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");
    private static final Set<String> TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private final StorageClient storageClient;
    private final StorageCleanup storageCleanup;
    private final SupabaseProperties supabaseProperties;
    private final PermissionChecker permissionChecker;

    /**
     * Checks that a file can be a trip's cover, before anything is stored.
     *
     * @contract
     *   - post: returns normally only for a JPEG, PNG or WebP of at most 5 MB whose content
     *           is what its type says
     *   - throws: ValidationException EMPTY_FILE, FILE_TOO_LARGE, UNSUPPORTED_FORMAT or
     *             INVALID_FILE_CONTENT
     */
    public void check(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ValidationException("EMPTY_FILE", "請選擇要上傳的封面圖片");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new ValidationException("FILE_TOO_LARGE", "封面圖片大小超過限制 (最大 5 MB)");
        }
        String type = file.getContentType();
        if (type == null || !TYPES.contains(type)) {
            throw new ValidationException("UNSUPPORTED_FORMAT", "不支援的圖片格式。支援格式：JPEG, PNG, WebP");
        }
        if (!FileValidationUtils.matchesMagicBytes(file, type)) {
            log.warn("Image content does not match declared MIME type: {}", type);
            throw new ValidationException("INVALID_FILE_CONTENT", "圖片內容與宣告的格式不符");
        }
    }

    /**
     * Stores a picture as a trip's cover. The trip is not changed: the caller makes the
     * address returned the trip's.
     *
     * @contract
     *   - pre: tripId != null, userId != null (the trip exists, so no file is left without one)
     *   - post: the file is at covers/{tripId}/{random}.{ext}; its public address is returned
     *   - throws: ValidationException as check(file), or FILE_READ_ERROR;
     *             ForbiddenException when the user may not edit the trip;
     *             StorageException when the store refuses it
     */
    public String store(UUID tripId, UUID userId, MultipartFile file) {
        if (tripId == null || userId == null) {
            throw new IllegalArgumentException("A cover belongs to a trip and is stored by someone");
        }
        check(file);
        if (!permissionChecker.canEdit(tripId, userId)) {
            throw new ForbiddenException("您沒有權限修改此行程");
        }

        String path = FOLDER + tripId + "/" + UUID.randomUUID() + "." + extensionOf(file.getOriginalFilename());
        try {
            String address = storageClient.uploadFile(supabaseProperties.getCoverImageBucket(), path,
                    file.getBytes(), file.getContentType());
            log.info("Uploaded cover image to {}", path);
            return address;
        } catch (IOException e) {
            log.error("Failed to read cover image content", e);
            throw new ValidationException("FILE_READ_ERROR", "無法讀取圖片內容");
        }
    }

    /**
     * Has a cover removed from the store once the current transaction commits.
     *
     * @contract
     *   - post: an address of a cover in our bucket: its file goes after the commit
     *           (StorageCleanup), and stays when the transaction rolls back
     *   - post: null, or an address that is not one of our covers: nothing happens
     *   - post: never throws
     */
    public void removeAfterCommit(UUID tripId, String coverAddress) {
        storagePathOf(coverAddress).ifPresent(path ->
                storageCleanup.removeAfterCommit(supabaseProperties.getCoverImageBucket(), List.of(path), tripId));
    }

    /**
     * @contract
     *   - post: the path inside the cover bucket that the address points at; empty when the
     *           address is not of that bucket, is not under covers/, or tries to leave it
     */
    Optional<String> storagePathOf(String address) {
        if (address == null || address.isEmpty()) {
            return Optional.empty();
        }
        String marker = "/public/" + supabaseProperties.getCoverImageBucket() + "/";
        int at = address.indexOf(marker);
        if (at < 0) {
            return Optional.empty();
        }
        String path = address.substring(at + marker.length());
        if (path.contains("..") || path.contains("//") || !path.startsWith(FOLDER)) {
            log.warn("Not the address of a cover: {}", address);
            return Optional.empty();
        }
        return Optional.of(path);
    }

    /** The extension to store under: the file's own when it is one of an image, else jpg. */
    private static String extensionOf(String fileName) {
        if (fileName == null || !fileName.contains(".")) {
            return DEFAULT_EXTENSION;
        }
        String extension = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase();
        return EXTENSIONS.contains(extension) ? extension : DEFAULT_EXTENSION;
    }
}
