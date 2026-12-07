package com.crowdfund.controller;

import com.crowdfund.entity.Campaign;
import com.crowdfund.entity.Contribution;
import com.crowdfund.entity.Role;
import com.crowdfund.entity.User;
import com.crowdfund.repository.ContributionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentProofControllerTest {

    @Mock
    private ContributionRepository contributionRepository;

    @TempDir
    Path tempDir;

    private PaymentProofController controller;
    private User owner;
    private User otherUser;
    private User creator;
    private Contribution contribution;

    @BeforeEach
    void setUp() throws Exception {
        controller = new PaymentProofController(contributionRepository);
        ReflectionTestUtils.setField(controller, "uploadDir", tempDir.toString());

        Path paymentsDir = tempDir.resolve("payments");
        Files.createDirectories(paymentsDir);
        Files.write(paymentsDir.resolve("upi_proof.png"),
                new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});

        owner = new User("Owner", "owner@example.com", "hash", Role.CONTRIBUTOR);
        otherUser = new User("Other", "other@example.com", "hash", Role.CONTRIBUTOR);
        creator = new User("Creator", "creator@example.com", "hash", Role.CREATOR);

        Campaign campaign = new Campaign();
        campaign.setCreator(creator);

        contribution = new Contribution();
        contribution.setContributor(owner);
        contribution.setCampaign(campaign);
        contribution.setPaymentScreenshotPath("/uploads/payments/upi_proof.png");
    }

    @Test
    @DisplayName("should reject unauthenticated requests")
    void shouldRejectUnauthenticated() {
        ResponseEntity<Resource> resp = controller.getPaymentProof(
                "upi_proof.png", null, new MockHttpServletRequest());
        assertEquals(HttpStatus.UNAUTHORIZED, resp.getStatusCode());
    }

    @Test
    @DisplayName("should reject traversal filenames")
    void shouldRejectBadFilename() {
        Authentication auth = authFor("admin@crowdfund.com", "ROLE_ADMIN");
        ResponseEntity<Resource> resp = controller.getPaymentProof(
                "../secret.png", auth, new MockHttpServletRequest());
        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode());
    }

    @Test
    @DisplayName("should enforce BOLA/IDOR protection against non-owner users")
    void shouldRejectOtherUsersProof() {
        when(contributionRepository.findByPaymentScreenshotPath("/uploads/payments/upi_proof.png"))
                .thenReturn(Optional.of(contribution));

        Authentication auth = authFor(otherUser.getEmail(), "ROLE_CONTRIBUTOR");
        ResponseEntity<Resource> resp = controller.getPaymentProof(
                "upi_proof.png", auth, new MockHttpServletRequest());
        assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode());
    }

    @Test
    @DisplayName("should allow owner, campaign creator, admin, and session uploader")
    void shouldAllowAuthorizedPrincipals() {
        when(contributionRepository.findByPaymentScreenshotPath("/uploads/payments/upi_proof.png"))
                .thenReturn(Optional.of(contribution));

        for (Authentication auth : List.of(
                authFor(owner.getEmail(), "ROLE_CONTRIBUTOR"),
                authFor(creator.getEmail(), "ROLE_CREATOR"),
                authFor("admin@crowdfund.com", "ROLE_ADMIN")
        )) {
            ResponseEntity<Resource> resp = controller.getPaymentProof(
                    "upi_proof.png", auth, new MockHttpServletRequest());
            assertEquals(HttpStatus.OK, resp.getStatusCode());
            assertEquals("nosniff", resp.getHeaders().getFirst("X-Content-Type-Options"));
        }

        when(contributionRepository.findByPaymentScreenshotPath("/uploads/payments/upi_proof.png"))
                .thenReturn(Optional.empty());
        MockHttpServletRequest reqWithSession = new MockHttpServletRequest();
        reqWithSession.getSession(true).setAttribute(
                PaymentProofController.SESSION_PENDING_PROOFS_KEY,
                Set.of("/uploads/payments/upi_proof.png"));

        ResponseEntity<Resource> sessionResp = controller.getPaymentProof(
                "upi_proof.png", authFor(owner.getEmail(), "ROLE_CONTRIBUTOR"), reqWithSession);
        assertEquals(HttpStatus.OK, sessionResp.getStatusCode());
    }

    private static Authentication authFor(String email, String role) {
        return new UsernamePasswordAuthenticationToken(
                email, "n/a", List.of(new SimpleGrantedAuthority(role)));
    }
}
