package com.j2s.attendance.repository;

import com.j2s.attendance.entity.LeaveUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LeaveUsageRepository extends JpaRepository<LeaveUsage, Long> {

    boolean existsByWorkerIdAndUsedOn(Long workerId, LocalDate usedOn);

    Optional<LeaveUsage> findByWorkerIdAndUsedOn(Long workerId, LocalDate usedOn);

    List<LeaveUsage> findByWorkerIdOrderByUsedOnDescIdDesc(Long workerId);

    List<LeaveUsage> findByWorkerIdAndUsedOnBetween(Long workerId, LocalDate start, LocalDate end);

    /** 기간 안의 확정 휴가 전체 (근태 요약용, 작업자까지 함께 조회) */
    @Query("SELECT u FROM LeaveUsage u JOIN FETCH u.worker WHERE u.usedOn BETWEEN :start AND :end")
    List<LeaveUsage> findAllWithWorkerBetween(@Param("start") LocalDate start, @Param("end") LocalDate end);

    int countByCondolenceEventId(Long condolenceEventId);

    void deleteByWorkerId(Long workerId);
}
