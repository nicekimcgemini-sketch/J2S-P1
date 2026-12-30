package com.j2s.attendance.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * 월차·여름휴가를 매일 오늘 날짜 기준으로 부여·소멸한다. 매월 1일분은 1일에 들어가고, 그날 서버가 한 번도
 * 켜지지 않았으면 다음에 켜지는 날 빠진 만큼 한꺼번에 채운다(LeaveGrantService 가 멱등).
 * 실행 시점을 이렇게 잡은 이유는 {@link HolidayAutoRegistrar} 와 같다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LeaveAutoGranter implements SmartInitializingSingleton {

    private final LeaveDailyGrantService dailyGrantService;
    private final Clock clock;

    @Override
    public void afterSingletonsInstantiated() {
        run();
    }

    @Scheduled(initialDelay = 3_600_000, fixedDelay = 3_600_000)
    public void run() {
        LocalDate today = LocalDate.now(clock);
        try {
            dailyGrantService.runOnce(today).ifPresent(result -> log.info("휴가 자동 부여·소멸 완료: {}", result));
        } catch (DataIntegrityViolationException e) {
            log.info("{} 휴가 자동 부여는 다른 인스턴스가 처리 중이라 건너뜀", today);
        } catch (RuntimeException e) {
            log.error("{} 휴가 자동 부여 실패 — 1시간 뒤 다시 시도하며, 휴가관리 화면에서 직접 실행할 수도 있음", today, e);
        }
    }
}
