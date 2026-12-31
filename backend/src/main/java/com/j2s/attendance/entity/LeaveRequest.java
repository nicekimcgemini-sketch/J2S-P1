package com.j2s.attendance.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 직원이 낸 휴가 신청. 신청만으로는 휴가가 차감되지 않고, 관리자가 승인할 때 {@link LeaveUsage} 가 만들어진다.
 * 실제로 확정된 휴가는 항상 LeaveUsage 를 기준으로 본다.
 */
@Entity
@Table(name = "leave_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LeaveRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "worker_id", nullable = false)
    private Worker worker;

    @Enumerated(EnumType.STRING)
    @Column(name = "leave_type", nullable = false, length = 16)
    private LeaveType type;

    @Column(name = "start_on", nullable = false)
    private LocalDate startOn;

    /** 마지막 사용일. 월차·여름휴가는 startOn 과 같다 */
    @Column(name = "end_on", nullable = false)
    private LocalDate endOn;

    /** 사용 일수(영업일) */
    @Column(nullable = false)
    private int days;

    /** 경조휴가만 */
    @Enumerated(EnumType.STRING)
    @Column(name = "condolence_reason", length = 32)
    private CondolenceReason reason;

    /** 경조휴가만 */
    @Column(name = "occurred_on")
    private LocalDate occurredOn;

    @Column(length = 200)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private LeaveRequestStatus status;

    @Column(name = "reject_reason", length = 200)
    private String rejectReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 승인·반려·취소 시각 */
    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    /** 승인·반려한 사람 — 파트장은 admin, AA 는 사번. 이 기능 이전 기록이나 본인 취소는 null */
    @Column(name = "decided_by", length = 50)
    private String decidedBy;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
