package com.j2s.attendance.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** PIN 인증 후의 짧은 로그인 상태. 토큰 원문은 저장하지 않고 SHA-256 만 둔다. */
@Entity
@Table(name = "leave_kiosk_sessions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class LeaveKioskSession {

    @Id
    @Column(name = "token_hash", length = 64)
    private String tokenHash;

    @Column(name = "worker_id", nullable = false)
    private Long workerId;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;
}
