package com.j2s.attendance.service;

import com.j2s.attendance.repository.LeaveGrantRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LeaveAutoGranterTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDate TODAY = LocalDate.parse("2027-02-01");

    @Mock private LeaveGrantRunRepository runRepository;
    @Mock private LeaveGrantService grantService;

    private LeaveAutoGranter granter;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atTime(0, 30).atZone(KST).toInstant(), KST);
        granter = new LeaveAutoGranter(new LeaveDailyGrantService(runRepository, grantService, clock), clock);
    }

    @Test
    void 오늘_날짜를_기준으로_부여한다() {
        granter.run();

        verify(runRepository).saveAndFlush(argThat(run -> run.getRunOn().equals(TODAY)));
        verify(grantService).run(TODAY);
    }

    @Test
    void 이미_처리한_날이면_다시_실행하지_않는다() {
        when(runRepository.existsById(TODAY)).thenReturn(true);

        granter.run();

        verifyNoInteractions(grantService);
    }

    @Test
    void 부여가_실패해도_서버_기동을_막지_않는다() {
        when(grantService.run(any())).thenThrow(new IllegalStateException("DB 오류"));

        assertThatCode(granter::afterSingletonsInstantiated).doesNotThrowAnyException();
    }
}
