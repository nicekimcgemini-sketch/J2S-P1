package com.j2s.attendance.repository;

import com.j2s.attendance.entity.LeaveUsage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LeaveUsageRepository extends JpaRepository<LeaveUsage, Long> {

    boolean existsByFreelancerIdAndUsedOn(Long freelancerId, LocalDate usedOn);

    Optional<LeaveUsage> findByFreelancerIdAndUsedOn(Long freelancerId, LocalDate usedOn);

    List<LeaveUsage> findByFreelancerIdOrderByUsedOnDescIdDesc(Long freelancerId);

    List<LeaveUsage> findByFreelancerIdAndUsedOnBetween(Long freelancerId, LocalDate start, LocalDate end);

    int countByCondolenceEventId(Long condolenceEventId);

    void deleteByFreelancerId(Long freelancerId);
}
