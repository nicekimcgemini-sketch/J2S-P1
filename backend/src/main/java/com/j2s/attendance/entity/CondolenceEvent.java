package com.j2s.attendance.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 경조사 1건. 사유별 인정 일수(영업일)를 이 단위로 센다.
 * 사용 기한과 증빙은 두지 않기로 해 발생일만 기록한다.
 */
@Entity
@Table(name = "condolence_events")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CondolenceEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "freelancer_id", nullable = false)
    private Freelancer freelancer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private CondolenceReason reason;

    @Column(name = "occurred_on", nullable = false)
    private LocalDate occurredOn;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
