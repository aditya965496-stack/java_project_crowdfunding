package com.crowdfund.repository;

import com.crowdfund.entity.PasswordResetRequest;
import com.crowdfund.entity.ResetRequestStatus;
import com.crowdfund.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PasswordResetRequestRepository extends JpaRepository<PasswordResetRequest, Long> {

    List<PasswordResetRequest> findByStatusOrderByRequestedAtDesc(ResetRequestStatus status);

    List<PasswordResetRequest> findAllByOrderByRequestedAtDesc();

    Optional<PasswordResetRequest> findFirstByUserAndStatusInOrderByRequestedAtDesc(
            User user, Collection<ResetRequestStatus> statuses);

    long countByStatus(ResetRequestStatus status);
}
