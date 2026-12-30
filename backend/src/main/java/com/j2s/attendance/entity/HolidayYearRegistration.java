package com.j2s.attendance.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 공휴일을 자동 등록한 연도. 한 번 처리한 연도는 다시 등록하지 않으므로 관리자가 지운 휴일이 되살아나지 않는다.
 */
@Entity
@Table(name = "holiday_year_registrations")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class HolidayYearRegistration {

    @Id
    @Column(name = "holiday_year")
    private Integer year;

    @Column(name = "registered_at", nullable = false)
    private LocalDateTime registeredAt;
}
