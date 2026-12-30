package com.j2s.attendance.service;

import com.j2s.attendance.dto.LeaveGrantRunDto;
import com.j2s.attendance.entity.LeaveGrantRun;
import com.j2s.attendance.repository.LeaveGrantRunRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class LeaveDailyGrantService {

    private final LeaveGrantRunRepository runRepository;
    private final LeaveGrantService grantService;
    private final Clock clock;

    /**
     * 그날의 부여·소멸을 한 번만 처리한다. 처리 기록과 부여가 한 트랜잭션이라 실패하면 함께 취소되고 다음에 다시 시도한다.
     *
     * @return 이미 처리한 날이면 비어 있음
     */
    @Transactional(timeout = 60)   // 다른 인스턴스가 잠금을 쥔 채 멈춰 있어도 기동이 막히지 않게 한다
    public Optional<LeaveGrantRunDto> runOnce(LocalDate today) {
        if (runRepository.existsById(today)) {
            return Optional.empty();
        }
        // 기록을 먼저 넣어, 다른 인스턴스와 동시에 실행되면 기본키 충돌로 한쪽만 진행되게 한다
        runRepository.saveAndFlush(new LeaveGrantRun(today, LocalDateTime.now(clock)));
        return Optional.of(grantService.run(today));
    }
}
