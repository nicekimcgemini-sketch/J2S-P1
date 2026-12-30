package com.j2s.attendance.repository;

import com.j2s.attendance.entity.LeaveRequest;
import com.j2s.attendance.entity.LeaveRequestStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {

    @Query("SELECT r FROM LeaveRequest r JOIN FETCH r.worker WHERE r.status = :status ORDER BY r.createdAt, r.id")
    List<LeaveRequest> findByStatusWithWorker(LeaveRequestStatus status);

    List<LeaveRequest> findByWorkerIdAndStatus(Long workerId, LeaveRequestStatus status);

    List<LeaveRequest> findTop20ByWorkerIdAndStatusInOrderByIdDesc(Long workerId, List<LeaveRequestStatus> statuses);

    /** 승인·반려·취소가 동시에 들어와도 한 번만 처리되도록 행을 잠근다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM LeaveRequest r WHERE r.id = :id")
    Optional<LeaveRequest> findForUpdate(Long id);

    void deleteByWorkerId(Long workerId);
}
