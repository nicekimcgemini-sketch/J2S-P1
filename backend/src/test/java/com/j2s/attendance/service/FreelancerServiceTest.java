package com.j2s.attendance.service;

import com.j2s.attendance.dto.AbsenceRequestDto;
import com.j2s.attendance.dto.FreelancerRequestDto;
import com.j2s.attendance.entity.Freelancer;
import com.j2s.attendance.entity.GrantStatus;
import com.j2s.attendance.entity.LeaveGrant;
import com.j2s.attendance.entity.LeaveType;
import com.j2s.attendance.repository.AbsenceRepository;
import com.j2s.attendance.repository.CondolenceEventRepository;
import com.j2s.attendance.repository.FreelancerRepository;
import com.j2s.attendance.repository.HolidayRepository;
import com.j2s.attendance.repository.LeaveGrantRepository;
import com.j2s.attendance.repository.LeaveUsageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 인원 등록과 결근 등록 규칙. 2027-06-15 는 화요일, 2027-06-19 는 토요일.
 */
@ExtendWith(MockitoExtension.class)
class FreelancerServiceTest {

    @Mock private FreelancerRepository freelancerRepository;
    @Mock private AbsenceRepository absenceRepository;
    @Mock private LeaveUsageRepository usageRepository;
    @Mock private LeaveGrantRepository grantRepository;
    @Mock private CondolenceEventRepository condolenceEventRepository;
    @Mock private HolidayRepository holidayRepository;

    private FreelancerService service;

    @BeforeEach
    void setUp() {
        BusinessDayCalendar calendar = new BusinessDayCalendar(
                holidayRepository, new WorkHourPolicy("09:00", "18:00", "19:00", "12:00", "13:00"));
        service = new FreelancerService(freelancerRepository, absenceRepository, usageRepository,
                grantRepository, condolenceEventRepository, calendar);

        lenient().when(holidayRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(List.of());
        lenient().when(absenceRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        lenient().when(freelancerRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private Freelancer existing() {
        Freelancer freelancer = Freelancer.builder().id(1L).name("홍길동")
                .joinedOn(LocalDate.parse("2027-03-10")).build();
        lenient().when(freelancerRepository.findById(1L)).thenReturn(Optional.of(freelancer));
        return freelancer;
    }

    // --- 인원 등록 ---

    @Test
    void 인원을_이름과_입사일로_등록한다() {
        Freelancer created = service.create(new FreelancerRequestDto("  홍길동  ", LocalDate.parse("2027-03-10"), null));

        assertThat(created.getName()).isEqualTo("홍길동");
        assertThat(created.getJoinedOn()).isEqualTo(LocalDate.parse("2027-03-10"));
        assertThat(created.getResignedOn()).isNull();
    }

    @Test
    void 퇴사일이_입사일보다_앞서면_거부한다() {
        FreelancerRequestDto request = new FreelancerRequestDto(
                "홍길동", LocalDate.parse("2027-03-10"), LocalDate.parse("2027-03-09"));

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("퇴사일은 입사일보다 앞설 수 없습니다");
    }

    @Test
    void 없는_인원을_조회하면_404() {
        when(freelancerRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(99L))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    // --- 결근 등록 ---

    @Test
    void 결근을_영업일에_등록한다() {
        Freelancer freelancer = existing();
        when(absenceRepository.existsByFreelancerIdAndAbsentOn(1L, LocalDate.parse("2027-06-15"))).thenReturn(false);
        when(usageRepository.existsByFreelancerIdAndUsedOn(1L, LocalDate.parse("2027-06-15"))).thenReturn(false);
        when(grantRepository.findByFreelancerIdAndTypeAndGrantedOn(1L, LeaveType.MONTHLY, LocalDate.parse("2027-07-01")))
                .thenReturn(Optional.empty());

        assertThat(service.addAbsence(1L, new AbsenceRequestDto(LocalDate.parse("2027-06-15"), "무단")).getAbsentOn())
                .isEqualTo(LocalDate.parse("2027-06-15"));
        assertThat(freelancer.getId()).isEqualTo(1L);
    }

    @Test
    void 주말에는_결근을_등록할_수_없다() {
        existing();
        AbsenceRequestDto request = new AbsenceRequestDto(LocalDate.parse("2027-06-19"), null);   // 토요일

        assertThatThrownBy(() -> service.addAbsence(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("주말·휴일에는 결근을 등록할 수 없습니다");
    }

    @Test
    void 재직_기간이_아닌_날짜에는_결근을_등록할_수_없다() {
        existing();
        AbsenceRequestDto request = new AbsenceRequestDto(LocalDate.parse("2027-02-15"), null);   // 입사 전

        assertThatThrownBy(() -> service.addAbsence(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("재직 기간이 아닌 날짜입니다");
    }

    @Test
    void 같은_날짜에_결근을_두_번_등록할_수_없다() {
        existing();
        when(absenceRepository.existsByFreelancerIdAndAbsentOn(1L, LocalDate.parse("2027-06-15"))).thenReturn(true);
        AbsenceRequestDto request = new AbsenceRequestDto(LocalDate.parse("2027-06-15"), null);

        assertThatThrownBy(() -> service.addAbsence(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("이미 등록된 결근일입니다");
    }

    @Test
    void 휴가를_쓴_날짜에는_결근을_등록할_수_없다() {
        existing();
        when(absenceRepository.existsByFreelancerIdAndAbsentOn(1L, LocalDate.parse("2027-06-15"))).thenReturn(false);
        when(usageRepository.existsByFreelancerIdAndUsedOn(1L, LocalDate.parse("2027-06-15"))).thenReturn(true);
        AbsenceRequestDto request = new AbsenceRequestDto(LocalDate.parse("2027-06-15"), null);

        assertThatThrownBy(() -> service.addAbsence(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("휴가 사용을 먼저 취소해주세요");
    }

    @Test
    void 결근을_등록하면_그_달_만근으로_받은_미사용_월차를_회수한다() {
        Freelancer freelancer = existing();
        when(absenceRepository.existsByFreelancerIdAndAbsentOn(any(), any())).thenReturn(false);
        when(usageRepository.existsByFreelancerIdAndUsedOn(any(), any())).thenReturn(false);
        LeaveGrant granted = LeaveGrant.builder().id(10L).freelancer(freelancer).type(LeaveType.MONTHLY)
                .grantedOn(LocalDate.parse("2027-07-01")).expiresOn(LocalDate.parse("2027-12-31"))
                .status(GrantStatus.AVAILABLE).build();
        when(grantRepository.findByFreelancerIdAndTypeAndGrantedOn(1L, LeaveType.MONTHLY, LocalDate.parse("2027-07-01")))
                .thenReturn(Optional.of(granted));

        service.addAbsence(1L, new AbsenceRequestDto(LocalDate.parse("2027-06-15"), null));

        verify(grantRepository).delete(granted);
    }

    @Test
    void 그_달_월차를_이미_썼으면_결근을_등록할_수_없다() {
        Freelancer freelancer = existing();
        when(absenceRepository.existsByFreelancerIdAndAbsentOn(any(), any())).thenReturn(false);
        when(usageRepository.existsByFreelancerIdAndUsedOn(any(), any())).thenReturn(false);
        LeaveGrant used = LeaveGrant.builder().id(10L).freelancer(freelancer).type(LeaveType.MONTHLY)
                .grantedOn(LocalDate.parse("2027-07-01")).expiresOn(LocalDate.parse("2027-12-31"))
                .status(GrantStatus.USED).build();
        when(grantRepository.findByFreelancerIdAndTypeAndGrantedOn(1L, LeaveType.MONTHLY, LocalDate.parse("2027-07-01")))
                .thenReturn(Optional.of(used));
        AbsenceRequestDto request = new AbsenceRequestDto(LocalDate.parse("2027-06-15"), null);

        assertThatThrownBy(() -> service.addAbsence(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("이미 사용했습니다");
        verify(grantRepository, never()).delete(any());
        verify(absenceRepository, never()).save(any());
    }

    // --- 삭제 ---

    @Test
    void 인원을_지우면_사용_부여_경조사_결근_순서로_함께_지운다() {
        Freelancer freelancer = existing();

        service.delete(1L);

        verify(usageRepository).deleteByFreelancerId(1L);
        verify(grantRepository).deleteByFreelancerId(1L);
        verify(condolenceEventRepository).deleteByFreelancerId(1L);
        verify(absenceRepository).deleteByFreelancerId(1L);
        verify(freelancerRepository).delete(freelancer);
    }
}
