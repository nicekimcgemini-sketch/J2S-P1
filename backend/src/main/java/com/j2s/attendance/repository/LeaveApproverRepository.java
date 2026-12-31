package com.j2s.attendance.repository;

import com.j2s.attendance.entity.LeaveApprover;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface LeaveApproverRepository extends JpaRepository<LeaveApprover, Long> {

    boolean existsByAaWorkerIdAndApWorkerId(Long aaWorkerId, Long apWorkerId);

    List<LeaveApprover> findByAaWorkerId(Long aaWorkerId);

    /** 새로 저장하기 전에 곧바로 지워야 유니크 제약에 걸리지 않는다 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM LeaveApprover a WHERE a.aaWorkerId = :aaWorkerId")
    void deleteByAa(Long aaWorkerId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM LeaveApprover a WHERE a.apWorkerId = :apWorkerId")
    void deleteByAp(Long apWorkerId);
}
