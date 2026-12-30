package com.j2s.attendance.repository;

import com.j2s.attendance.entity.HolidayYearRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HolidayYearRegistrationRepository extends JpaRepository<HolidayYearRegistration, Integer> {
}
