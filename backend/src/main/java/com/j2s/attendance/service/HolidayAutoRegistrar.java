package com.j2s.attendance.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.MonthDay;

/**
 * 매년 12월 30일부터 다음 해 공휴일을 자동 등록한다.
 * Cloud Run 은 요청이 없으면 인스턴스가 0개가 되어 정해진 시각의 cron 을 놓칠 수 있다. 그래서 기동할 때와
 * 1시간마다 확인하고, 연말에 한 번도 켜지지 않았다면 새해 첫 기동 때 올해분을 채운다.
 * 기동 때는 웹 서버가 포트를 열기 전에 끝낸다 — 포트를 연 뒤에는 요청 처리 중이 아니면 CPU 가 거의 배정되지
 * 않아 백그라운드 작업이 트랜잭션을 연 채 멈춘다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HolidayAutoRegistrar implements SmartInitializingSingleton {

    private static final MonthDay NEXT_YEAR_FROM = MonthDay.of(12, 30);

    private final HolidayYearService holidayYearService;
    private final Clock clock;

    @Override
    public void afterSingletonsInstantiated() {
        run();
    }

    @Scheduled(initialDelay = 3_600_000, fixedDelay = 3_600_000)
    public void run() {
        LocalDate today = LocalDate.now(clock);
        register(today.getYear());
        if (!MonthDay.from(today).isBefore(NEXT_YEAR_FROM)) {
            register(today.getYear() + 1);
        }
    }

    private void register(int year) {
        try {
            int added = holidayYearService.registerOnce(year);
            if (added > 0) {
                log.info("{}년 공휴일 {}건 자동 등록", year, added);
            }
        } catch (DataIntegrityViolationException e) {
            log.info("{}년 공휴일은 다른 인스턴스가 등록 중이라 건너뜀", year);
        } catch (RuntimeException e) {
            log.error("{}년 공휴일 자동 등록 실패 — 공휴일 관리 화면에서 직접 등록 필요", year, e);
        }
    }
}
