package com.j2s.attendance.entity;

import jakarta.persistence.*;
import lombok.*;

/** AA 한 명이 휴가 승인을 맡은 AP 한 명. AP 한 명을 여러 AA 가 맡을 수도 있다. */
@Entity
@Table(name = "leave_approvers",
       uniqueConstraints = @UniqueConstraint(name = "uk_leave_approver", columnNames = {"aa_worker_id", "ap_worker_id"}))
@Getter @NoArgsConstructor @AllArgsConstructor @Builder
public class LeaveApprover {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "aa_worker_id", nullable = false)
    private Long aaWorkerId;

    @Column(name = "ap_worker_id", nullable = false)
    private Long apWorkerId;
}
