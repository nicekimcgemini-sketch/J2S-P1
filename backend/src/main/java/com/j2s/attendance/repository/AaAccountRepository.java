package com.j2s.attendance.repository;

import com.j2s.attendance.entity.AaAccount;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface AaAccountRepository extends JpaRepository<AaAccount, Long> {

    /** 동시에 여러 번 시도해 실패 횟수 제한을 피하지 못하도록 행을 잠근다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM AaAccount a WHERE a.workerId = :workerId")
    Optional<AaAccount> findForUpdate(Long workerId);
}
