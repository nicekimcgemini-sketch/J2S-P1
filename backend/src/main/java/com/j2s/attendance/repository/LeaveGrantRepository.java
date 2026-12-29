package com.j2s.attendance.repository;

import com.j2s.attendance.entity.GrantStatus;
import com.j2s.attendance.entity.LeaveGrant;
import com.j2s.attendance.entity.LeaveType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface LeaveGrantRepository extends JpaRepository<LeaveGrant, Long> {

    /** 같은 날짜 중복 부여 차단 — 부여 처리를 여러 번 실행해도 안전하게 만드는 검사 */
    boolean existsByFreelancerIdAndTypeAndGrantedOn(Long freelancerId, LeaveType type, LocalDate grantedOn);

    java.util.Optional<LeaveGrant> findByFreelancerIdAndTypeAndGrantedOn(
            Long freelancerId, LeaveType type, LocalDate grantedOn);

    /** 사용 시 소비할 부여 건을 오래된 것부터 (먼저 소멸할 것부터 쓰도록) */
    List<LeaveGrant> findByFreelancerIdAndTypeAndStatusOrderByGrantedOnAscIdAsc(
            Long freelancerId, LeaveType type, GrantStatus status);

    List<LeaveGrant> findByFreelancerIdOrderByGrantedOnAscIdAsc(Long freelancerId);

    int countByFreelancerIdAndTypeAndStatus(Long freelancerId, LeaveType type, GrantStatus status);

    /** 사용기한이 지난 미사용 건 */
    List<LeaveGrant> findByStatusAndExpiresOnBefore(GrantStatus status, LocalDate date);

    /** 퇴사일이 지난 사람의 미사용 건 */
    List<LeaveGrant> findByStatusAndFreelancer_ResignedOnBefore(GrantStatus status, LocalDate date);

    void deleteByFreelancerId(Long freelancerId);
}
