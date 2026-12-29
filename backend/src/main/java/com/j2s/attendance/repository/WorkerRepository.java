package com.j2s.attendance.repository;

import com.j2s.attendance.entity.Worker;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WorkerRepository extends JpaRepository<Worker, Long> {
    Optional<Worker> findByEmployeeNo(String employeeNo);

    /** 휴가관리 화면의 명부 — 입사일이 입력된 사람을 먼저, 그 다음 미입력자 */
    List<Worker> findAllByOrderByJoinedOnAscIdAsc();

    /** 월차·여름휴가 부여 대상 — 입사일이 입력된 작업자만 */
    List<Worker> findByJoinedOnIsNotNullOrderByJoinedOnAscIdAsc();
}
