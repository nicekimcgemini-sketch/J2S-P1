package com.j2s.attendance.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HolidayAutoRegistrarTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @Mock
    private HolidayYearService holidayYearService;

    private void runOn(LocalDate today) {
        new HolidayAutoRegistrar(holidayYearService, Clock.fixed(today.atStartOfDay(KST).toInstant(), KST)).run();
    }

    @Test
    void 십이월_29일에는_올해만_확인한다() {
        runOn(LocalDate.of(2027, 12, 29));

        verify(holidayYearService).registerOnce(2027);
        verifyNoMoreInteractions(holidayYearService);
    }

    @Test
    void 십이월_30일부터_다음_해를_등록한다() {
        runOn(LocalDate.of(2027, 12, 30));

        verify(holidayYearService).registerOnce(2028);
    }

    @Test
    void 연말에_놓쳤으면_새해_첫_실행에서_올해를_등록한다() {
        runOn(LocalDate.of(2028, 1, 3));

        verify(holidayYearService).registerOnce(2028);
        verifyNoMoreInteractions(holidayYearService);
    }

    @Test
    void 올해_등록이_실패해도_다음_해는_진행한다() {
        when(holidayYearService.registerOnce(2027)).thenThrow(new IllegalStateException("DB 오류"));

        runOn(LocalDate.of(2027, 12, 30));

        verify(holidayYearService).registerOnce(2028);
    }
}
