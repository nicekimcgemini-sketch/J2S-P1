package com.j2s.attendance.repository;

import com.j2s.attendance.entity.LeaveUsage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LeaveUsageRepository extends JpaRepository<LeaveUsage, Long> {

    boolean existsByWorkerIdAndUsedOn(Long workerId, LocalDate usedOn);

    Optional<LeaveUsage> findByWorkerIdAndUsedOn(Long workerId, LocalDate usedOn);

    List<LeaveUsage> findByWorkerIdOrderByUsedOnDescIdDesc(Long workerId);

    List<LeaveUsage> findByWorkerIdAndUsedOnBetween(Long workerId, LocalDate start, LocalDate end);

    int countByCondolenceEventId(Long condolenceEventId);

    void deleteByWorkerId(Long workerId);
}
