package com.j2s.attendance.service;

import com.j2s.attendance.entity.Holiday;
import com.j2s.attendance.entity.HolidayYearRegistration;
import com.j2s.attendance.repository.HolidayRepository;
import com.j2s.attendance.repository.HolidayYearRegistrationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class HolidayYearService {

    private final HolidayRepository holidayRepository;
    private final HolidayYearRegistrationRepository registrationRepository;
    private final Clock clock;

    /**
     * 그해 공휴일을 한 번만 등록한다. 이미 등록된 날짜는 관리자가 넣은 이름을 그대로 둔다.
     *
     * @return 새로 등록한 건수 (이미 처리한 연도면 0)
     */
    @Transactional(timeout = 30)   // 다른 인스턴스가 잠금을 쥔 채 멈춰 있어도 기동이 막히지 않게 한다
    public int registerOnce(int year) {
        if (registrationRepository.existsById(year)) {
            return 0;
        }
        SortedMap<LocalDate, String> calendar = KoreanHolidayCalendar.of(year);
        // 처리 기록을 먼저 넣어, 다른 인스턴스와 동시에 실행되면 기본키 충돌로 한쪽만 진행되게 한다
        registrationRepository.saveAndFlush(new HolidayYearRegistration(year, LocalDateTime.now(clock)));

        Set<LocalDate> existing = holidayRepository
                .findByDateBetweenOrderByDateAsc(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)).stream()
                .map(Holiday::getDate)
                .collect(Collectors.toSet());
        List<Holiday> missing = calendar.entrySet().stream()
                .filter(e -> !existing.contains(e.getKey()))
                .map(e -> Holiday.builder().date(e.getKey()).name(e.getValue()).build())
                .toList();
        holidayRepository.saveAll(missing);
        return missing.size();
    }
}
