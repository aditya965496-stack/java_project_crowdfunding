package com.crowdfund.service;

import com.crowdfund.exception.BusinessRuleException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Production-ready file upload service.
 * Enforces strict MIME checking, magic-byte inspection, file size bounds,
 * and path-traversal immunization.
 */
@Service
public class FileUploadService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadService.class);

    @Value("${crowdfund.upload.dir:./uploads}")
    private String uploadBaseDir;

    @Value("${crowdfund.upload.max-size-bytes:5242880}") // 5 MB
    private long maxFileSizeBytes;

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp"
    );

    // Magic numbers
    private static final byte[] JPEG_MAGIC = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_MAGIC = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47};
    private static final byte[] RIFF_MAGIC = new byte[]{0x52, 0x49, 0x46, 0x46};
    private static final byte[] WEBP_MAGIC = new byte[]{0x57, 0x45, 0x42, 0x50};

    /**
     * Stores an uploaded campaign image securely and returns the web-accessible URL path.
     */
    public String storeCampaignImage(InputStream inputStream, String originalFilename,
                                    String reportedMimeType, long contentLength) throws IOException {
        return storeImage(inputStream, originalFilename, reportedMimeType, contentLength, "campaigns", "");
    }

    /**
     * Stores an uploaded payment proof screenshot securely and returns the web-accessible URL path.
     */
    public String storePaymentScreenshot(InputStream inputStream, String originalFilename,
                                         String reportedMimeType, long contentLength) throws IOException {
        return storeImage(inputStream, originalFilename, reportedMimeType, contentLength, "payments", "upi_");
    }

    private String storeImage(InputStream inputStream, String originalFilename, String reportedMimeType,
                              long contentLength, String subDir, String filePrefix) throws IOException {
        if (inputStream == null) {
            throw new BusinessRuleException("Upload stream is empty.");
        }

        if (contentLength > maxFileSizeBytes) {
            throw new BusinessRuleException("File size exceeds maximum permitted limit of " + (maxFileSizeBytes / (1024 * 1024)) + " MB.");
        }

        if (reportedMimeType == null || !ALLOWED_MIME_TYPES.contains(reportedMimeType.toLowerCase(Locale.ROOT))) {
            throw new BusinessRuleException("Invalid file type: " + reportedMimeType + ". Only JPEG, PNG, and WebP images are allowed.");
        }

        if (originalFilename != null && !originalFilename.isBlank()) {
            int dotIdx = originalFilename.lastIndexOf('.');
            if (dotIdx >= 0 && dotIdx < originalFilename.length() - 1) {
                String ext = originalFilename.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
                if (!ALLOWED_EXTENSIONS.contains(ext)) {
                    throw new BusinessRuleException("Unsupported file extension: ." + ext);
                }
            }
        }

        byte[] fileBytes = inputStream.readNBytes((int) maxFileSizeBytes + 1);
        if (fileBytes.length > maxFileSizeBytes) {
            throw new BusinessRuleException("File size exceeds maximum limit of " + (maxFileSizeBytes / (1024 * 1024)) + " MB.");
        }

        String detectedExtension = detectAndValidateExtension(fileBytes);

        Path targetDir = Paths.get(uploadBaseDir, subDir).toAbsolutePath().normalize();
        Files.createDirectories(targetDir);

        String safeFileName = filePrefix + UUID.randomUUID() + "." + detectedExtension;
        Path destination = targetDir.resolve(safeFileName).normalize();

        if (!destination.startsWith(targetDir)) {
            throw new BusinessRuleException("Path traversal attempt detected.");
        }

        try (InputStream byteStream = new ByteArrayInputStream(fileBytes)) {
            Files.copy(byteStream, destination, StandardCopyOption.REPLACE_EXISTING);
        }
        log.info("Securely stored uploaded {} image: {}", subDir, safeFileName);

        return "/uploads/" + subDir + "/" + safeFileName;
    }

    private String detectAndValidateExtension(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            throw new BusinessRuleException("File is empty or too small to be a valid image.");
        }

        // Check JPEG
        if (bytes[0] == JPEG_MAGIC[0] && bytes[1] == JPEG_MAGIC[1] && bytes[2] == JPEG_MAGIC[2]) {
            return "jpg";
        }

        // Check PNG
        if (bytes[0] == PNG_MAGIC[0] && bytes[1] == PNG_MAGIC[1] &&
                bytes[2] == PNG_MAGIC[2] && bytes[3] == PNG_MAGIC[3]) {
            return "png";
        }

        // Check WebP (RIFF....WEBP)
        if (bytes[0] == RIFF_MAGIC[0] && bytes[1] == RIFF_MAGIC[1] &&
                bytes[2] == RIFF_MAGIC[2] && bytes[3] == RIFF_MAGIC[3] &&
                bytes[8] == WEBP_MAGIC[0] && bytes[9] == WEBP_MAGIC[1] &&
                bytes[10] == WEBP_MAGIC[2] && bytes[11] == WEBP_MAGIC[3]) {
            return "webp";
        }

        throw new BusinessRuleException("File header does not match a valid JPEG, PNG, or WebP image signature.");
    }
}
