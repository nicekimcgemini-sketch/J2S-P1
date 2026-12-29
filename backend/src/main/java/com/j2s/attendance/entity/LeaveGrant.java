package com.j2s.attendance.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 부여된 휴가 <b>1일</b>. 월차·여름휴가만 부여 대상이고 경조휴가는 부여하지 않는다.
 * 잔여일수는 {@link GrantStatus#AVAILABLE} 건수이며, 사용·소멸은 상태 전환으로 이력이 남는다.
 * (freelancer, type, grantedOn) 유니크 제약이 같은 날짜 중복 부여를 막는다.
 */
@Entity
@Table(name = "leave_grants",
       uniqueConstraints = @UniqueConstraint(name = "uk_grant_freelancer_type_date",
                                             columnNames = {"freelancer_id", "leave_type", "granted_on"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LeaveGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "freelancer_id", nullable = false)
    private Freelancer freelancer;

    @Enumerated(EnumType.STRING)
    @Column(name = "leave_type", nullable = false, length = 16)
    private LeaveType type;

    @Column(name = "granted_on", nullable = false)
    private LocalDate grantedOn;

    /** 사용기한 — 부여된 연도의 12월 31일 */
    @Column(name = "expires_on", nullable = false)
    private LocalDate expiresOn;

    /** 월차의 만근 대상 월(그 달 1일). 여름휴가는 null */
    @Column(name = "target_month")
    private LocalDate targetMonth;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private GrantStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "expiry_reason", length = 16)
    private ExpiryReason expiryReason;

    @Column(name = "expired_at")
    private LocalDateTime expiredAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public void expire(ExpiryReason reason, LocalDateTime at) {
        this.status = GrantStatus.EXPIRED;
        this.expiryReason = reason;
        this.expiredAt = at;
    }
}
