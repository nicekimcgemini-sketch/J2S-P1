package com.j2s.attendance.repository;

import com.j2s.attendance.entity.Absence;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AbsenceRepository extends JpaRepository<Absence, Long> {

    boolean existsByWorkerIdAndAbsentOn(Long workerId, LocalDate absentOn);

    Optional<Absence> findByWorkerIdAndAbsentOn(Long workerId, LocalDate absentOn);

    List<Absence> findByWorkerIdOrderByAbsentOnDesc(Long workerId);

    List<Absence> findByWorkerIdAndAbsentOnBetween(Long workerId, LocalDate start, LocalDate end);

    void deleteByWorkerId(Long workerId);
}
