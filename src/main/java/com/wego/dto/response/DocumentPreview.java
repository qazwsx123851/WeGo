package com.wego.dto.response;

/**
 * A document's file, to be shown in the page: what it holds, what it is called and what
 * kind of file it is.
 *
 * @param content the file's bytes, never empty
 * @param originalFileName the name the file had when it was uploaded
 * @param mimeType the kind of file, as checked at upload
 */
public record DocumentPreview(byte[] content, String originalFileName, String mimeType) {
}
