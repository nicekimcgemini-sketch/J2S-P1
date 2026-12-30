package com.j2s.attendance.repository;

import com.j2s.attendance.entity.LeaveKioskSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;

public interface LeaveKioskSessionRepository extends JpaRepository<LeaveKioskSession, String> {

    @Modifying
    @Query("DELETE FROM LeaveKioskSession s WHERE s.expiresAt < :time")
    void deleteByExpiresAtBefore(LocalDateTime time);

    @Modifying
    @Query("DELETE FROM LeaveKioskSession s WHERE s.workerId = :workerId")
    void deleteByWorkerId(Long workerId);
}
