package com.j2s.attendance.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 휴가 사용 1일. 모든 휴가가 1일 단위이므로 한 사람의 같은 날짜에는 1건만 둔다.
 * 월차·여름휴가는 소비한 {@link LeaveGrant} 를 가리키고, 경조휴가는 grant 없이
 * {@link CondolenceEvent} 를 가리킨다.
 */
@Entity
@Table(name = "leave_usages",
       uniqueConstraints = @UniqueConstraint(name = "uk_usage_freelancer_date",
                                             columnNames = {"freelancer_id", "used_on"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LeaveUsage {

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

    @Column(name = "used_on", nullable = false)
    private LocalDate usedOn;

    /** 월차·여름휴가가 소비한 부여 건. 경조휴가는 null */
    @JsonIgnore
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "grant_id", unique = true)
    private LeaveGrant grant;

    /** 경조휴가가 속한 경조사. 월차·여름휴가는 null */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "condolence_event_id")
    private CondolenceEvent condolenceEvent;

    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
