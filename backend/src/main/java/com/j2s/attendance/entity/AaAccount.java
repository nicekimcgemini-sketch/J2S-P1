package com.j2s.attendance.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 파트장이 AA 로 지정한 직원의 관리자 화면 계정. 행이 있으면 AA, 없으면 일반직원(AP)이다.
 * Worker 는 관리자 API 응답으로 그대로 나가므로 해시가 섞이지 않게 테이블을 나눴다.
 */
@Entity
@Table(name = "aa_accounts")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AaAccount {

    @Id
    @Column(name = "worker_id")
    private Long workerId;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    /** 임시 비밀번호라 새로 정하기 전에는 관리자 기능을 쓸 수 없다 */
    @Column(name = "must_change", nullable = false)
    private boolean mustChange;

    /** 비밀번호가 바뀔 때마다 새 값이 된다. 로그인할 때 세션에 적어 둔 값과 다르면 그 세션은 끊긴다. */
    @Column(name = "credential_key", nullable = false, length = 36)
    private String credentialKey;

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
