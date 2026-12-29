package com.j2s.attendance.service;

import com.j2s.attendance.entity.Holiday;
import com.j2s.attendance.repository.HolidayRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 영업일 달력. 영업일 판정 자체는 출퇴근 쪽과 같은 규칙({@link WorkHourPolicy#isWorkday})을 쓴다 —
 * 주말과 관리자가 등록한 휴일({@code holidays} 테이블)이 아닌 날.
 *
 * <p>휴일 집합은 호출하는 쪽이 한 번 조회해 넘긴다. 월차 만근 판정처럼 여러 달을 훑는 계산에서
 * 날짜마다 DB를 때리지 않기 위함이다.
 */
@Component
@RequiredArgsConstructor
public class BusinessDayCalendar {

    private final HolidayRepository holidayRepository;
    private final WorkHourPolicy workHourPolicy;

    @Transactional(readOnly = true)
    public Set<LocalDate> holidaysBetween(LocalDate start, LocalDate end) {
        Set<LocalDate> dates = new HashSet<>();
        holidayRepository.findByDateBetweenOrderByDateAsc(start, end).forEach(h -> dates.add(h.getDate()));
        return dates;
    }

    /** 모든 휴일 (조회 범위를 미리 알기 어려운 계산용) */
    @Transactional(readOnly = true)
    public Set<LocalDate> allHolidays() {
        Set<LocalDate> dates = new HashSet<>();
        holidayRepository.findAll().stream().map(Holiday::getDate).forEach(dates::add);
        return dates;
    }

    public boolean isBusinessDay(LocalDate date, Set<LocalDate> holidays) {
        return workHourPolicy.isWorkday(date, holidays);
    }

    public List<LocalDate> businessDaysOf(YearMonth month, Set<LocalDate> holidays) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = month.atDay(1); !d.isAfter(month.atEndOfMonth()); d = d.plusDays(1)) {
            if (isBusinessDay(d, holidays)) {
                days.add(d);
            }
        }
        return days;
    }

    /** start(포함)부터 영업일을 count 개 모아서 반환 — 경조휴가 일수 배정에 쓴다 */
    public List<LocalDate> nextBusinessDays(LocalDate start, int count, Set<LocalDate> holidays) {
        List<LocalDate> days = new ArrayList<>();
        LocalDate d = start;
        // 휴일이 길게 이어져도 멈추도록 넉넉한 상한을 둔다
        for (int guard = 0; days.size() < count && guard < 400; guard++, d = d.plusDays(1)) {
            if (isBusinessDay(d, holidays)) {
                days.add(d);
            }
        }
        return days;
    }
}
