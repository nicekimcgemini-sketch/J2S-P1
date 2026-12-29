package com.j2s.attendance.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 휴가 관리 대상 프리랜서. QR 출퇴근의 {@link Worker} 와 달리 관리자가 직접 등록하며
 * 입사일·퇴사일로 월차·여름휴가 부여 여부를 판단한다.
 */
@Entity
@Table(name = "freelancers")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Freelancer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "joined_on", nullable = false)
    private LocalDate joinedOn;

    /** null 이면 재직 중. 퇴사일 당일까지는 휴가를 쓸 수 있고 다음 날부터 소멸한다. */
    @Column(name = "resigned_on")
    private LocalDate resignedOn;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    /** date 에 재직 중인지 (입사일·퇴사일 당일 포함) */
    public boolean isEmployedOn(LocalDate date) {
        if (date.isBefore(joinedOn)) {
            return false;
        }
        return resignedOn == null || !date.isAfter(resignedOn);
    }
}
