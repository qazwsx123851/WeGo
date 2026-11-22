package com.wego.service.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wego.config.SupabaseProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;

/**
 * Supabase Storage client for file operations.
 *
 * Uses Supabase Storage REST API:
 * - Upload: POST /storage/v1/object/{bucket}/{path}
 * - Download: GET /storage/v1/object/{bucket}/{path}
 * - Delete: DELETE /storage/v1/object/{bucket}/{paths}
 * - Signed URL: POST /storage/v1/object/sign/{bucket}/{path}
 *
 * @contract
 *   - pre: SupabaseProperties must be configured with valid url and serviceKey
 *   - post: All operations use service key for authentication
 *
 * @see StorageClient
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "wego.supabase.url")
// Not in the e2e profile: its database and sign-in are in memory, and so is its storage
// (MockStorageClient takes over when this bean is absent). Every other profile defines
// wego.supabase.url — empty when it is not configured — so this client is the one in use
// there, and says that it is not configured when asked to store something.
@Profile("!e2e")
public class SupabaseStorageClient implements StorageClient {

    private static final String STORAGE_BASE_PATH = "/storage/v1/object";

    private final SupabaseProperties properties;
    /** RestTemplate for API calls (signed URL, metadata) — short timeouts. */
    private final RestTemplate apiRestTemplate;
    /** RestTemplate for file transfers (upload/download) — longer timeouts. */
    private final RestTemplate fileRestTemplate;
    private final ObjectMapper objectMapper;
    private final boolean enabled;

    @org.springframework.beans.factory.annotation.Autowired
    public SupabaseStorageClient(SupabaseProperties properties) {
        this.properties = properties;

        SimpleClientHttpRequestFactory apiFactory = new SimpleClientHttpRequestFactory();
        apiFactory.setConnectTimeout(3_000);
        apiFactory.setReadTimeout(5_000);
        this.apiRestTemplate = new RestTemplate(apiFactory);

        SimpleClientHttpRequestFactory fileFactory = new SimpleClientHttpRequestFactory();
        fileFactory.setConnectTimeout(5_000);
        fileFactory.setReadTimeout(30_000);
        this.fileRestTemplate = new RestTemplate(fileFactory);

        this.objectMapper = new ObjectMapper();
        this.enabled = checkEnabled(properties);
    }

    /**
     * Test-friendly constructor allowing injection of RestTemplates.
     */
    SupabaseStorageClient(SupabaseProperties properties,
                          RestTemplate apiRestTemplate,
                          RestTemplate fileRestTemplate) {
        this.properties = properties;
        this.apiRestTemplate = apiRestTemplate;
        this.fileRestTemplate = fileRestTemplate;
        this.objectMapper = new ObjectMapper();
        this.enabled = checkEnabled(properties);
    }

    private boolean checkEnabled(SupabaseProperties props) {
        boolean isEnabled = props.getUrl() != null &&
                       !props.getUrl().isBlank() &&
                       props.getServiceKey() != null &&
                       !props.getServiceKey().isBlank();

        if (!isEnabled) {
            log.warn("Supabase Storage is NOT properly configured. " +
                     "URL: {}, ServiceKey: {}",
                     props.getUrl() != null ? "set" : "missing",
                     props.getServiceKey() != null ? "set" : "missing");
        } else {
            log.info("Supabase Storage initialized with URL: {}", props.getUrl());
        }
        return isEnabled;
    }

    /**
     * Checks if Supabase storage is properly configured.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * {@inheritDoc}
     *
     * @contract
     *   - pre: bucket != null, path != null, content != null
     *   - post: Returns public URL of uploaded file
     *   - throws: StorageException if upload fails
     */
    @Override
    public String uploadFile(String bucket, String path, byte[] content, String mimeType) {
        if (!enabled) {
            log.error("Cannot upload file: Supabase Storage is not configured. " +
                      "Please set SUPABASE_URL and SUPABASE_SERVICE_KEY environment variables.");
            throw StorageException.uploadFailed("Supabase Storage is not configured");
        }

        log.debug("Uploading file to {}/{}", bucket, path);

        String url = buildStorageUrl(bucket, path);

        HttpHeaders headers = createAuthHeaders();
        headers.setContentType(MediaType.parseMediaType(mimeType));

        HttpEntity<byte[]> entity = new HttpEntity<>(content, headers);

        try {
            ResponseEntity<String> response = fileRestTemplate.exchange(
                    url,
                    HttpMethod.POST,
                    entity,
                    String.class
            );

            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("Successfully uploaded file to {}/{}", bucket, path);
                return buildPublicUrl(bucket, path);
            } else {
                throw StorageException.uploadFailed("Unexpected response: " + response.getStatusCode());
            }
        } catch (HttpClientErrorException e) {
            log.error("Failed to upload file to {}/{}: {}", bucket, path, e.getMessage());
            if (e.getStatusCode() == HttpStatus.CONFLICT) {
                // File already exists, try to update
                return updateFile(bucket, path, content, mimeType);
            }
            throw StorageException.uploadFailed(e.getMessage());
        } catch (Exception e) {
            log.error("Failed to upload file to {}/{}", bucket, path, e);
            throw StorageException.uploadFailed(e.getMessage());
        }
    }

    /**
     * Updates an existing file in storage.
     */
    private String updateFile(String bucket, String path, byte[] content, String mimeType) {
        log.debug("Updating existing file at {}/{}", bucket, path);

        String url = buildStorageUrl(bucket, path);

        HttpHeaders headers = createAuthHeaders();
        headers.setContentType(MediaType.parseMediaType(mimeType));

        HttpEntity<byte[]> entity = new HttpEntity<>(content, headers);

        try {
            ResponseEntity<String> response = fileRestTemplate.exchange(
                    url,
                    HttpMethod.PUT,
                    entity,
                    String.class
            );

            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("Successfully updated file at {}/{}", bucket, path);
                return buildPublicUrl(bucket, path);
            } else {
                throw StorageException.uploadFailed("Unexpected response: " + response.getStatusCode());
            }
        } catch (Exception e) {
            log.error("Failed to update file at {}/{}", bucket, path, e);
            throw StorageException.uploadFailed(e.getMessage());
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] downloadFile(String bucket, String path) {
        log.debug("Downloading file from {}/{}", bucket, path);

        String url = buildStorageUrl(bucket, path);

        HttpHeaders headers = createAuthHeaders();
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        try {
            ResponseEntity<byte[]> response = fileRestTemplate.exchange(
                    url,
                    HttpMethod.GET,
                    entity,
                    byte[].class
            );

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                log.debug("Successfully downloaded file from {}/{}", bucket, path);
                return response.getBody();
            } else {
                throw StorageException.downloadFailed("Unexpected response: " + response.getStatusCode());
            }
        } catch (HttpClientErrorException.NotFound e) {
            throw StorageException.fileNotFound(path);
        } catch (Exception e) {
            log.error("Failed to download file from {}/{}", bucket, path, e);
            throw StorageException.downloadFailed(e.getMessage());
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteFile(String bucket, String path) {
        log.debug("Deleting file from {}/{}", bucket, path);

        // Supabase delete endpoint expects a JSON body with prefixes array
        String url = properties.getUrl() + STORAGE_BASE_PATH + "/" + bucket;

        HttpHeaders headers = createAuthHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> body = new HashMap<>();
        body.put("prefixes", new String[]{path});

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<String> response = apiRestTemplate.exchange(
                    url,
                    HttpMethod.DELETE,
                    entity,
                    String.class
            );

            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("Successfully deleted file from {}/{}", bucket, path);
            } else {
                throw StorageException.deleteFailed("Unexpected response: " + response.getStatusCode());
            }
        } catch (HttpClientErrorException.NotFound e) {
            log.warn("File not found for deletion: {}/{}", bucket, path);
            // Silently ignore - file doesn't exist anyway
        } catch (Exception e) {
            log.error("Failed to delete file from {}/{}", bucket, path, e);
            throw StorageException.deleteFailed(e.getMessage());
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getSignedUrl(String bucket, String path, int expiresInSeconds) {
        log.debug("Generating signed URL for {}/{} (expires in {} seconds)", bucket, path, expiresInSeconds);

        String url = properties.getUrl() + STORAGE_BASE_PATH + "/sign/" + bucket + "/" + path;

        HttpHeaders headers = createAuthHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> body = new HashMap<>();
        body.put("expiresIn", expiresInSeconds);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<String> response = apiRestTemplate.exchange(
                    url,
                    HttpMethod.POST,
                    entity,
                    String.class
            );

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode json = objectMapper.readTree(response.getBody());
                String signedURL = json.path("signedURL").asText();

                if (signedURL != null && !signedURL.isEmpty()) {
                    // If the signed URL is relative, prepend the base URL with storage path
                    if (signedURL.startsWith("/")) {
                        signedURL = properties.getUrl() + "/storage/v1" + signedURL;
                    }
                    log.debug("Generated signed URL for {}/{}", bucket, path);
                    return signedURL;
                }
            }
            throw new StorageException("SIGNED_URL_FAILED", "無法生成簽名 URL");
        } catch (StorageException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to generate signed URL for {}/{}", bucket, path, e);
            throw new StorageException("SIGNED_URL_FAILED", "無法生成簽名 URL: " + e.getMessage(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean fileExists(String bucket, String path) {
        log.debug("Checking if file exists: {}/{}", bucket, path);

        String url = buildStorageUrl(bucket, path);

        HttpHeaders headers = createAuthHeaders();
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        try {
            ResponseEntity<Void> response = apiRestTemplate.exchange(
                    url,
                    HttpMethod.HEAD,
                    entity,
                    Void.class
            );
            return response.getStatusCode().is2xxSuccessful();
        } catch (HttpClientErrorException.NotFound e) {
            return false;
        } catch (Exception e) {
            log.warn("Error checking file existence: {}/{}", bucket, path, e);
            return false;
        }
    }

    /**
     * Creates HTTP headers with Supabase authentication.
     */
    private HttpHeaders createAuthHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + properties.getServiceKey());
        headers.set("apikey", properties.getServiceKey());
        return headers;
    }

    /**
     * Builds the storage API URL for a file.
     */
    private String buildStorageUrl(String bucket, String path) {
        return properties.getUrl() + STORAGE_BASE_PATH + "/" + bucket + "/" + path;
    }

    /**
     * Builds the public URL for an uploaded file.
     */
    private String buildPublicUrl(String bucket, String path) {
        return properties.getUrl() + STORAGE_BASE_PATH + "/public/" + bucket + "/" + path;
    }
}
