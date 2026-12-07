package com.crowdfund.controller;

import com.crowdfund.entity.Contribution;
import com.crowdfund.entity.Role;
import com.crowdfund.entity.User;
import com.crowdfund.service.ContributionService;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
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
    private ContributionService contributionService;

    @TempDir
    Path tempDir;

    private PaymentProofController controller;
    private Contribution ownedContribution;

    @BeforeEach
    void setUp() throws Exception {
        controller = new PaymentProofController(contributionService);
        ReflectionTestUtils.setField(controller, "uploadDir", tempDir.toString());

        Path paymentsDir = tempDir.resolve("payments");
        Files.createDirectories(paymentsDir);
        Files.write(paymentsDir.resolve("upi_proof1.png"), new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47});

        User owner = new User("Owner", "owner@test.com", "hash", Role.CONTRIBUTOR);
        ownedContribution = new Contribution();
        ownedContribution.setId(1L);
        ownedContribution.setContributor(owner);
        ownedContribution.setPaymentScreenshotPath("/uploads/payments/upi_proof1.png");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("should return 401 when unauthenticated")
    void shouldRejectUnauthenticated() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        ResponseEntity<Resource> resp = controller.getPaymentProof("upi_proof1.png", req);
        assertEquals(HttpStatus.UNAUTHORIZED, resp.getStatusCode());
    }

    @Test
    @DisplayName("should return 403 when another user tries to access someone else's proof")
    void shouldBlockIdorAccess() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("attacker@test.com", "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_CONTRIBUTOR")))
        );
        when(contributionService.findByPaymentScreenshotPath("/uploads/payments/upi_proof1.png"))
                .thenReturn(Optional.of(ownedContribution));

        ResponseEntity<Resource> resp = controller.getPaymentProof("upi_proof1.png", new MockHttpServletRequest());
        assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode());
    }

    @Test
    @DisplayName("should allow owning contributor and ADMIN to access proof")
    void shouldAllowOwnerAndAdmin() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("owner@test.com", "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_CONTRIBUTOR")))
        );
        when(contributionService.findByPaymentScreenshotPath("/uploads/payments/upi_proof1.png"))
                .thenReturn(Optional.of(ownedContribution));

        ResponseEntity<Resource> ownerResp = controller.getPaymentProof("upi_proof1.png", new MockHttpServletRequest());
        assertEquals(HttpStatus.OK, ownerResp.getStatusCode());

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin@crowdfund.com", "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );
        ResponseEntity<Resource> adminResp = controller.getPaymentProof("upi_proof1.png", new MockHttpServletRequest());
        assertEquals(HttpStatus.OK, adminResp.getStatusCode());
    }

    @Test
    @DisplayName("should allow pre-submit session preview only for uploading session")
    void shouldAllowSessionPendingPreview() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("owner@test.com", "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_CONTRIBUTOR")))
        );
        when(contributionService.findByPaymentScreenshotPath("/uploads/payments/upi_proof1.png"))
                .thenReturn(Optional.empty());

        MockHttpServletRequest req = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(PaymentProofController.SESSION_PENDING_PROOFS_KEY, Set.of("upi_proof1.png"));
        req.setSession(session);

        ResponseEntity<Resource> resp = controller.getPaymentProof("upi_proof1.png", req);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
    }
}
