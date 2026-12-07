package com.crowdfund.controller;

import com.crowdfund.entity.Contribution;
import com.crowdfund.repository.ContributionRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Authenticated, authorization-enforced endpoint for UPI payment screenshots.
 * Prevents IDOR/BOLA exposure of private payment proofs via static resource routes.
 */
@RestController
@RequestMapping("/uploads/payments")
public class PaymentProofController {

    public static final String SESSION_PENDING_PROOFS_KEY = "CROWDFUND_PENDING_PAYMENT_PROOFS";
    private static final Pattern SAFE_FILENAME = Pattern.compile("^[A-Za-z0-9._-]{1,120}$");

    private final ContributionRepository contributionRepository;

    @Value("${crowdfund.upload.dir:./uploads}")
    private String uploadDir = "./uploads";

    public PaymentProofController(ContributionRepository contributionRepository) {
        this.contributionRepository = contributionRepository;
    }

    @GetMapping("/{fileName:.+}")
    public ResponseEntity<Resource> getPaymentProof(@PathVariable("fileName") String fileName,
                                                    Authentication authentication,
                                                    HttpServletRequest request) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null || authentication.getName().isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        if (fileName == null || !SAFE_FILENAME.matcher(fileName).matches() || fileName.contains("..")) {
            return ResponseEntity.badRequest().build();
        }

        String proofPath = "/uploads/payments/" + fileName;
        if (!isAuthorized(proofPath, authentication, request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        try {
            Path paymentsDir = Paths.get(uploadDir, "payments").toAbsolutePath().normalize();
            Path targetFile = paymentsDir.resolve(fileName).normalize();
            if (!targetFile.startsWith(paymentsDir) || !Files.isRegularFile(targetFile) || !Files.isReadable(targetFile)) {
                return ResponseEntity.notFound().build();
            }

            Resource resource = new UrlResource(targetFile.toUri());
            MediaType mediaType = resolveSafeImageMediaType(targetFile);

            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .cacheControl(CacheControl.noStore().mustRevalidate())
                    .header("X-Content-Type-Options", "nosniff")
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + fileName + "\"")
                    .body(resource);
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    private boolean isAuthorized(String proofPath, Authentication authentication, HttpServletRequest request) {
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (isAdmin) {
            return true;
        }

        String callerEmail = authentication.getName();
        Optional<Contribution> contribOpt = contributionRepository.findByPaymentScreenshotPath(proofPath);
        if (contribOpt.isPresent()) {
            Contribution c = contribOpt.get();
            if (c.getContributor() != null && c.getContributor().getEmail() != null
                    && c.getContributor().getEmail().equalsIgnoreCase(callerEmail)) {
                return true;
            }
            return c.getCampaign() != null
                    && c.getCampaign().getCreator() != null
                    && c.getCampaign().getCreator().getEmail() != null
                    && c.getCampaign().getCreator().getEmail().equalsIgnoreCase(callerEmail);
        }

        HttpSession session = request.getSession(false);
        if (session != null) {
            Object attr = session.getAttribute(SESSION_PENDING_PROOFS_KEY);
            if (attr instanceof Set<?> pendingSet && pendingSet.contains(proofPath)) {
                return true;
            }
        }
        return false;
    }

    private static MediaType resolveSafeImageMediaType(Path file) throws IOException {
        String probed = Files.probeContentType(file);
        if ("image/png".equalsIgnoreCase(probed)) {
            return MediaType.IMAGE_PNG;
        }
        if ("image/jpeg".equalsIgnoreCase(probed)) {
            return MediaType.IMAGE_JPEG;
        }
        if ("image/webp".equalsIgnoreCase(probed)) {
            return MediaType.parseMediaType("image/webp");
        }
        String lower = file.getFileName().toString().toLowerCase();
        if (lower.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (lower.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        return MediaType.IMAGE_JPEG;
    }
}
