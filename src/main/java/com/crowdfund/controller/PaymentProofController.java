package com.crowdfund.controller;

import com.crowdfund.entity.Contribution;
import com.crowdfund.service.ContributionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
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
 * Authorized controller for streaming uploaded UPI payment proof screenshots.
 * Prevents unauthenticated access and cross-account IDOR by verifying that the
 * requester is an ADMIN, the owning contributor, or the uploading session.
 */
@RestController
@RequestMapping("/uploads/payments")
public class PaymentProofController {

    public static final String SESSION_PENDING_PROOFS_KEY = "PENDING_PAYMENT_PROOFS";
    private static final Pattern SAFE_FILENAME = Pattern.compile("^[a-zA-Z0-9._-]+$");

    private final ContributionService contributionService;

    @Value("${crowdfund.upload.dir:./uploads}")
    private String uploadDir;

    public PaymentProofController(ContributionService contributionService) {
        this.contributionService = contributionService;
    }

    @GetMapping("/{filename}")
    public ResponseEntity<Resource> getPaymentProof(@PathVariable("filename") String filename,
                                                    HttpServletRequest request) throws IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        if (filename == null || !SAFE_FILENAME.matcher(filename).matches() || filename.contains("..")) {
            return ResponseEntity.badRequest().build();
        }

        String requestedPath = "/uploads/payments/" + filename;
        if (!isAuthorized(auth, requestedPath, filename, request.getSession(false))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        Path paymentsDir = Paths.get(uploadDir, "payments").toAbsolutePath().normalize();
        Path filePath = paymentsDir.resolve(filename).normalize();
        if (!filePath.startsWith(paymentsDir) || !Files.isRegularFile(filePath)) {
            return ResponseEntity.notFound().build();
        }

        MediaType mediaType = resolveSafeImageMediaType(filename);
        byte[] bytes = Files.readAllBytes(filePath);

        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store, max-age=0")
                .header("X-Content-Type-Options", "nosniff")
                .body(new ByteArrayResource(bytes));
    }

    private boolean isAuthorized(Authentication auth, String requestedPath, String filename, HttpSession session) {
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (isAdmin) {
            return true;
        }

        Optional<Contribution> contribOpt = contributionService.findByPaymentScreenshotPath(requestedPath);
        if (contribOpt.isPresent()) {
            Contribution c = contribOpt.get();
            return c.getContributor() != null
                    && auth.getName() != null
                    && auth.getName().equalsIgnoreCase(c.getContributor().getEmail());
        }

        // Allow pre-submission preview strictly for the session that uploaded the file
        if (session != null) {
            Object attr = session.getAttribute(SESSION_PENDING_PROOFS_KEY);
            if (attr instanceof Set<?> pendingSet) {
                return pendingSet.contains(filename);
            }
        }
        return false;
    }

    private MediaType resolveSafeImageMediaType(String filename) {
        String lower = filename.toLowerCase();
        if (lower.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        } else if (lower.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        return MediaType.IMAGE_JPEG;
    }
}
