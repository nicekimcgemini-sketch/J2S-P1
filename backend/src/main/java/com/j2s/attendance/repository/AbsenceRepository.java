package com.j2s.attendance.repository;

import com.j2s.attendance.entity.Absence;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AbsenceRepository extends JpaRepository<Absence, Long> {

    boolean existsByFreelancerIdAndAbsentOn(Long freelancerId, LocalDate absentOn);

    Optional<Absence> findByFreelancerIdAndAbsentOn(Long freelancerId, LocalDate absentOn);

    List<Absence> findByFreelancerIdOrderByAbsentOnDesc(Long freelancerId);

    List<Absence> findByFreelancerIdAndAbsentOnBetween(Long freelancerId, LocalDate start, LocalDate end);

    void deleteByFreelancerId(Long freelancerId);
}
