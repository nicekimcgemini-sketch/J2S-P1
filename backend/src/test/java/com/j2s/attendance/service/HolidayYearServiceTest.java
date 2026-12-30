package com.j2s.attendance.service;

import com.j2s.attendance.entity.Holiday;
import com.j2s.attendance.repository.HolidayRepository;
import com.j2s.attendance.repository.HolidayYearRegistrationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HolidayYearServiceTest {

    @Mock
    private HolidayRepository holidayRepository;
    @Mock
    private HolidayYearRegistrationRepository registrationRepository;
    @Captor
    private ArgumentCaptor<List<Holiday>> saved;

    private HolidayYearService service;

    @BeforeEach
    void setUp() {
        service = new HolidayYearService(holidayRepository, registrationRepository, Clock.systemDefaultZone());
    }

    @Test
    void 이미_등록된_날짜는_빼고_등록한다() {
        LocalDate newYear = LocalDate.of(2027, 1, 1);
        when(holidayRepository.findByDateBetweenOrderByDateAsc(newYear, LocalDate.of(2027, 12, 31)))
                .thenReturn(List.of(Holiday.builder().date(newYear).name("신정").build()));

        assertThat(service.registerOnce(2027)).isEqualTo(23);

        verify(registrationRepository).saveAndFlush(any());
        verify(holidayRepository).saveAll(saved.capture());
        assertThat(saved.getValue()).extracting(Holiday::getDate).doesNotContain(newYear).hasSize(23);
    }

    @Test
    void 처리한_연도는_다시_등록하지_않아_지운_휴일이_되살아나지_않는다() {
        when(registrationRepository.existsById(2027)).thenReturn(true);

        assertThat(service.registerOnce(2027)).isZero();

        verifyNoInteractions(holidayRepository);
    }
}
