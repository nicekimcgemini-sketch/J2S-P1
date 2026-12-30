package com.j2s.attendance.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 현장 PC 휴가 등록용 개인 PIN. 관리자가 임시 PIN 을 발급하고 본인이 첫 로그인 때 바꾼다.
 * Worker 는 관리자 API 응답으로 그대로 나가므로 해시가 섞이지 않게 테이블을 나눴다.
 */
@Entity
@Table(name = "leave_pins")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LeavePin {

    @Id
    @Column(name = "worker_id")
    private Long workerId;

    @Column(name = "pin_hash", nullable = false, length = 100)
    private String pinHash;

    /** 임시 PIN 이라 새 PIN 으로 바꾸기 전에는 휴가 화면을 쓸 수 없다 */
    @Column(name = "must_change", nullable = false)
    private boolean mustChange;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public boolean isLockedAt(LocalDateTime now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }
}
