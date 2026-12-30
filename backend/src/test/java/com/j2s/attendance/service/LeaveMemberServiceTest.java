package com.j2s.attendance.service;

import com.j2s.attendance.dto.AbsenceRequestDto;
import com.j2s.attendance.dto.LeaveProfileRequestDto;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.repository.AbsenceRepository;
import com.j2s.attendance.repository.CondolenceEventRepository;
import com.j2s.attendance.repository.HolidayRepository;
import com.j2s.attendance.repository.LeaveGrantRepository;
import com.j2s.attendance.repository.LeaveRequestRepository;
import com.j2s.attendance.repository.LeaveUsageRepository;
import com.j2s.attendance.repository.WorkerRepository;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 휴가 대상자의 입사일·퇴사일 설정과 결근 등록 규칙.
 * 명부는 기기관리와 같은 작업자를 쓰므로 여기서 사람을 새로 만들지 않는다.
 * 2027-06-15 는 화요일, 2027-06-19 는 토요일.
 */
@ExtendWith(MockitoExtension.class)
class LeaveMemberServiceTest {

    @Mock private WorkerRepository workerRepository;
    @Mock private AbsenceRepository absenceRepository;
    @Mock private LeaveUsageRepository usageRepository;
    @Mock private LeaveGrantRepository grantRepository;
    @Mock private CondolenceEventRepository condolenceEventRepository;
    @Mock private HolidayRepository holidayRepository;
    @Mock private LeaveRequestRepository requestRepository;

    private LeaveMemberService service;

    @BeforeEach
    void setUp() {
        BusinessDayCalendar calendar = new BusinessDayCalendar(
                holidayRepository, new WorkHourPolicy("09:00", "18:00", "19:00", "12:00", "13:00"));
        service = new LeaveMemberService(workerRepository, absenceRepository, usageRepository,
                grantRepository, condolenceEventRepository, requestRepository, calendar);

        lenient().when(holidayRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(List.of());
        lenient().when(absenceRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        lenient().when(workerRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    /** 기기 등록으로 만들어진 작업자 — 관리자가 입사일을 채운 상태 */
    private Worker member() {
        Worker worker = Worker.builder().id(1L).name("홍길동").employeeNo("S06098")
                .joinedOn(LocalDate.parse("2027-03-10")).build();
        lenient().when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));
        return worker;
    }

    /** 기기만 등록하고 입사일은 아직 안 채운 작업자 */
    private Worker memberWithoutProfile() {
        Worker worker = Worker.builder().id(2L).name("김신입").employeeNo("S06200").build();
        lenient().when(workerRepository.findById(2L)).thenReturn(Optional.of(worker));
        return worker;
    }

    // --- 입사일·퇴사일 ---

    @Test
    void 입사일을_채우면_휴가_대상이_된다() {
        Worker worker = memberWithoutProfile();
        assertThat(worker.hasLeaveProfile()).isFalse();

        Worker updated = service.setProfile(2L, new LeaveProfileRequestDto(LocalDate.parse("2027-04-01"), null));

        assertThat(updated.getJoinedOn()).isEqualTo(LocalDate.parse("2027-04-01"));
        assertThat(updated.hasLeaveProfile()).isTrue();
        assertThat(updated.getName()).isEqualTo("김신입");          // 이름·사번은 기기관리 쪽 값을 그대로 쓴다
        assertThat(updated.getEmployeeNo()).isEqualTo("S06200");
    }

    @Test
    void 퇴사일이_입사일보다_앞서면_거부한다() {
        LeaveProfileRequestDto request = new LeaveProfileRequestDto(
                LocalDate.parse("2027-03-10"), LocalDate.parse("2027-03-09"));

        assertThatThrownBy(() -> service.setProfile(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("퇴사일은 입사일보다 앞설 수 없습니다");
    }

    @Test
    void 없는_작업자를_조회하면_404() {
        when(workerRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(99L))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void 명부는_기기관리에_등록된_작업자를_그대로_쓴다() {
        when(workerRepository.findAllByOrderByJoinedOnAscIdAsc())
                .thenReturn(List.of(Worker.builder().id(1L).name("홍길동").employeeNo("S06098").build()));

        assertThat(service.getAll()).singleElement()
                .satisfies(worker -> assertThat(worker.getEmployeeNo()).isEqualTo("S06098"));
    }

    // --- 결근 등록 ---

    @Test
    void 결근을_영업일에_등록한다() {
        member();
        when(absenceRepository.existsByWorkerIdAndAbsentOn(1L, LocalDate.parse("2027-06-15"))).thenReturn(false);
        when(usageRepository.existsByWorkerIdAndUsedOn(1L, LocalDate.parse("2027-06-15"))).thenReturn(false);

        assertThat(service.addAbsence(1L, new AbsenceRequestDto(LocalDate.parse("2027-06-15"), "무단")).getAbsentOn())
                .isEqualTo(LocalDate.parse("2027-06-15"));
    }

    @Test
    void 입사일이_없으면_결근을_등록할_수_없다() {
        memberWithoutProfile();
        AbsenceRequestDto request = new AbsenceRequestDto(LocalDate.parse("2027-06-15"), null);

        assertThatThrownBy(() -> service.addAbsence(2L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("입사일을 먼저 입력해주세요");
    }

    @Test
    void 주말에는_결근을_등록할_수_없다() {
        member();
        AbsenceRequestDto request = new AbsenceRequestDto(LocalDate.parse("2027-06-19"), null);   // 토요일

        assertThatThrownBy(() -> service.addAbsence(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("주말·휴일에는 결근을 등록할 수 없습니다");
    }

    @Test
    void 재직_기간이_아닌_날짜에는_결근을_등록할_수_없다() {
        member();
        AbsenceRequestDto request = new AbsenceRequestDto(LocalDate.parse("2027-02-15"), null);   // 입사 전

        assertThatThrownBy(() -> service.addAbsence(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("재직 기간이 아닌 날짜입니다");
    }

    @Test
    void 같은_날짜에_결근을_두_번_등록할_수_없다() {
        member();
        when(absenceRepository.existsByWorkerIdAndAbsentOn(1L, LocalDate.parse("2027-06-15"))).thenReturn(true);
        AbsenceRequestDto request = new AbsenceRequestDto(LocalDate.parse("2027-06-15"), null);

        assertThatThrownBy(() -> service.addAbsence(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("이미 등록된 결근일입니다");
    }

    @Test
    void 휴가를_쓴_날짜에는_결근을_등록할_수_없다() {
        member();
        when(absenceRepository.existsByWorkerIdAndAbsentOn(1L, LocalDate.parse("2027-06-15"))).thenReturn(false);
        when(usageRepository.existsByWorkerIdAndUsedOn(1L, LocalDate.parse("2027-06-15"))).thenReturn(true);
        AbsenceRequestDto request = new AbsenceRequestDto(LocalDate.parse("2027-06-15"), null);

        assertThatThrownBy(() -> service.addAbsence(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("휴가 사용을 먼저 취소해주세요");
    }

    @Test
    void 결근을_등록해도_이미_부여된_월차는_그대로_둔다() {
        member();
        when(absenceRepository.existsByWorkerIdAndAbsentOn(any(), any())).thenReturn(false);
        when(usageRepository.existsByWorkerIdAndUsedOn(any(), any())).thenReturn(false);

        service.addAbsence(1L, new AbsenceRequestDto(LocalDate.parse("2027-06-15"), null));

        // 만근 조건을 두지 않으므로 결근은 부여에 손대지 않는다
        verifyNoInteractions(grantRepository);
    }

    // --- 휴가 기록 초기화 ---

    @Test
    void 휴가_기록_초기화는_사용_부여_경조사_결근을_지우고_입사일을_비운다() {
        Worker worker = member();

        service.resetLeaveData(1L);

        verify(usageRepository).deleteByWorkerId(1L);
        verify(grantRepository).deleteByWorkerId(1L);
        verify(condolenceEventRepository).deleteByWorkerId(1L);
        verify(absenceRepository).deleteByWorkerId(1L);
        assertThat(worker.getJoinedOn()).isNull();
        assertThat(worker.getResignedOn()).isNull();
        // 작업자 자체는 기기관리 쪽 명부이므로 남는다
        verify(workerRepository, org.mockito.Mockito.never()).delete(any());
    }
}
