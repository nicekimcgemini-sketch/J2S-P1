package com.j2s.attendance.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 관리자가 등록한 결근 1일. 해당 월 영업일에 1건이라도 있으면 그 달은 만근이 아니다.
 */
@Entity
@Table(name = "absences",
       uniqueConstraints = @UniqueConstraint(name = "uk_absence_freelancer_date",
                                             columnNames = {"freelancer_id", "absent_on"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Absence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "freelancer_id", nullable = false)
    private Freelancer freelancer;

    @Column(name = "absent_on", nullable = false)
    private LocalDate absentOn;

    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
