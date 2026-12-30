package com.j2s.attendance.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 휴가 자동 부여를 마친 날. 하루 한 번만, 여러 인스턴스 중 하나만 처리하게 한다. */
@Entity
@Table(name = "leave_grant_runs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class LeaveGrantRun {

    @Id
    @Column(name = "run_on")
    private LocalDate runOn;

    @Column(name = "ran_at", nullable = false)
    private LocalDateTime ranAt;
}
