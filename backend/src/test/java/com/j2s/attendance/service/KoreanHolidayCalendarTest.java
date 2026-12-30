package com.j2s.attendance.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KoreanHolidayCalendarTest {

    /** 우주항공청 「2027년 월력요항」: 일요일을 뺀 공휴일 24일 (대체공휴일 7일 포함) */
    @Test
    void 월력요항_2027년과_일치한다() {
        assertThat(KoreanHolidayCalendar.of(2027).entrySet().stream()
                .map(e -> e.getKey().toString().substring(5) + " " + e.getValue()))
                .containsExactly(
                        "01-01 신정",
                        "02-06 설날 연휴", "02-07 설날", "02-08 설날 연휴", "02-09 대체공휴일(설날)",
                        "03-01 삼일절",
                        "05-01 노동절", "05-03 대체공휴일(노동절)", "05-05 어린이날", "05-13 부처님오신날",
                        "06-06 현충일",
                        "07-17 제헌절", "07-19 대체공휴일(제헌절)",
                        "08-15 광복절", "08-16 대체공휴일(광복절)",
                        "09-14 추석 연휴", "09-15 추석", "09-16 추석 연휴",
                        "10-03 개천절", "10-04 대체공휴일(개천절)", "10-09 한글날", "10-11 대체공휴일(한글날)",
                        "12-25 성탄절", "12-27 대체공휴일(성탄절)");
    }

    @Test
    void 추석_연휴가_토요일과_겹치면_대체공휴일이_없다() {
        assertThat(KoreanHolidayCalendar.of(2026))
                .containsEntry(LocalDate.of(2026, 9, 26), "추석 연휴")
                .doesNotContainKey(LocalDate.of(2026, 9, 28));
    }

    @Test
    void 추석과_개천절이_겹치면_연휴_다음_날이_대체공휴일이다() {
        assertThat(KoreanHolidayCalendar.of(2028))
                .containsEntry(LocalDate.of(2028, 10, 3), "추석·개천절")
                .containsEntry(LocalDate.of(2028, 10, 5), "대체공휴일(추석·개천절)")
                .doesNotContainKey(LocalDate.of(2028, 10, 6));
    }

    @Test
    void 지원_범위의_모든_연도를_계산한다() {
        for (int year = KoreanHolidayCalendar.FIRST_YEAR; year <= KoreanHolidayCalendar.LAST_YEAR; year++) {
            assertThat(KoreanHolidayCalendar.of(year)).hasSizeGreaterThanOrEqualTo(15);
        }
        assertThat(KoreanHolidayCalendar.LAST_YEAR).isEqualTo(2050);
    }

    @Test
    void 음력_날짜가_없는_연도는_거부한다() {
        assertThatThrownBy(() -> KoreanHolidayCalendar.of(2051)).isInstanceOf(IllegalArgumentException.class);
    }
}
