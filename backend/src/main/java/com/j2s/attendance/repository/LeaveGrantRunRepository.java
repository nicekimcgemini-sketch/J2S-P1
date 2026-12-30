package com.j2s.attendance.repository;

import com.j2s.attendance.entity.LeaveGrantRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

public interface LeaveGrantRunRepository extends JpaRepository<LeaveGrantRun, LocalDate> {
}
