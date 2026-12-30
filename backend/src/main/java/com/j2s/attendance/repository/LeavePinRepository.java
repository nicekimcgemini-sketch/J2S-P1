package com.j2s.attendance.repository;

import com.j2s.attendance.entity.LeavePin;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface LeavePinRepository extends JpaRepository<LeavePin, Long> {

    /** 동시에 여러 번 시도해 실패 횟수 제한을 피하지 못하도록 행을 잠근다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM LeavePin p WHERE p.workerId = :workerId")
    Optional<LeavePin> findForUpdate(Long workerId);
}
