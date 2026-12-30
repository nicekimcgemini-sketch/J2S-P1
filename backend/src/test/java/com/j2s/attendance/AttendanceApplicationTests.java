package com.j2s.attendance;

import com.j2s.attendance.repository.HolidayRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 스프링 컨텍스트가 정상적으로 뜨는지만 확인하는 최소 회귀 테스트.
 * 빈 배선(WebConfig의 app.cors.allowed-origins 등 필수 프로퍼티)이 깨지면 여기서 바로 드러난다.
 */
@SpringBootTest
@ActiveProfiles("test")
class AttendanceApplicationTests {

    @Autowired
    private HolidayRepository holidayRepository;

    @Test
    void contextLoads() {
    }

    @Test
    void 기동이_끝나면_올해_공휴일이_등록돼_있다() {
        assertThat(holidayRepository.existsByDate(LocalDate.of(LocalDate.now().getYear(), 1, 1))).isTrue();
    }
}
