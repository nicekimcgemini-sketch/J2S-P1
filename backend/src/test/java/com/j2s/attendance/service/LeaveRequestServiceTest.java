package com.j2s.attendance.service;

import com.j2s.attendance.dto.LeaveApplyRequestDto;
import com.j2s.attendance.dto.LeaveRequestDto;
import com.j2s.attendance.entity.CondolenceReason;
import com.j2s.attendance.entity.LeaveRequest;
import com.j2s.attendance.entity.LeaveRequestStatus;
import com.j2s.attendance.entity.LeaveType;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.repository.LeaveRequestRepository;
import com.j2s.attendance.repository.WorkerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 오늘 = 2027-06-14(월) */
@ExtendWith(MockitoExtension.class)
class LeaveRequestServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDate TODAY = LocalDate.parse("2027-06-14");
    private static final LocalDate TUESDAY = LocalDate.parse("2027-06-15");

    @Mock private LeaveRequestRepository requestRepository;
    @Mock private WorkerRepository workerRepository;
    @Mock private LeaveService leaveService;
    @Mock private AaService aaService;

    private LeaveRequestService service;
    private Worker worker;

    @BeforeEach
    void setUp() {
        service = new LeaveRequestService(requestRepository, workerRepository, leaveService, aaService,
                Clock.fixed(TODAY.atTime(9, 0).atZone(KST).toInstant(), KST));
        worker = Worker.builder().id(1L).name("홍길동").employeeNo("S12345").joinedOn(LocalDate.parse("2027-01-04")).build();
        lenient().when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));
        lenient().when(requestRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private LeaveRequest pending(LeaveType type, LocalDate startOn, LocalDate endOn) {
        return LeaveRequest.builder().id(7L).worker(worker).type(type).startOn(startOn).endOn(endOn).days(1)
                .status(LeaveRequestStatus.PENDING).build();
    }

    private LeaveApplyRequestDto monthly(LocalDate date) {
        return new LeaveApplyRequestDto(LeaveType.MONTHLY, date, null, null, " 개인 사정 ");
    }

    @Test
    void 신청하면_대기_상태로_저장되고_휴가는_차감되지_않는다() {
        when(leaveService.countUsable(1L, LeaveType.MONTHLY, TUESDAY)).thenReturn(1);

        LeaveRequestDto result = service.apply(1L, monthly(TUESDAY));

        assertThat(result.status()).isEqualTo(LeaveRequestStatus.PENDING);
        assertThat(result.note()).isEqualTo("개인 사정");
        verify(leaveService, never()).use(any(), any());
    }

    @Test
    void 대기_중인_신청까지_합치면_잔여를_넘는_신청은_거부한다() {
        when(leaveService.countUsable(1L, LeaveType.MONTHLY, TUESDAY)).thenReturn(1);
        LocalDate other = LocalDate.parse("2027-06-16");
        when(requestRepository.findByWorkerIdAndStatus(1L, LeaveRequestStatus.PENDING))
                .thenReturn(List.of(pending(LeaveType.MONTHLY, other, other)));

        assertThatThrownBy(() -> service.apply(1L, monthly(TUESDAY)))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("남은 일수가 없습니다");
    }

    @Test
    void 지난_날짜의_월차는_신청할_수_없다() {
        assertThatThrownBy(() -> service.apply(1L, monthly(TODAY.minusDays(3))))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("지난 날짜");
    }

    @Test
    void 경조휴가_대기_기간과_겹치면_409() {
        when(leaveService.countUsable(1L, LeaveType.MONTHLY, TUESDAY)).thenReturn(3);
        when(requestRepository.findByWorkerIdAndStatus(1L, LeaveRequestStatus.PENDING))
                .thenReturn(List.of(pending(LeaveType.CONDOLENCE, TODAY, TODAY.plusDays(2))));

        assertThatThrownBy(() -> service.apply(1L, monthly(TUESDAY)))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
    }

    @Test
    void 경조휴가는_배정될_첫날과_마지막_날을_저장한다() {
        LocalDate friday = LocalDate.parse("2027-06-18");
        when(leaveService.condolenceDates(1L, CondolenceReason.PARENT_DEATH, friday))
                .thenReturn(List.of(friday, friday.plusDays(3), friday.plusDays(4)));

        LeaveRequestDto result = service.apply(1L, new LeaveApplyRequestDto(
                LeaveType.CONDOLENCE, friday, CondolenceReason.PARENT_DEATH, friday, null));

        assertThat(result.startOn()).isEqualTo(friday);
        assertThat(result.endOn()).isEqualTo(friday.plusDays(4));
        assertThat(result.days()).isEqualTo(3);
    }

    @Test
    void 승인하면_기존_사용_등록을_거쳐_확정된다() {
        LeaveRequest request = pending(LeaveType.MONTHLY, TUESDAY, TUESDAY);
        when(requestRepository.findForUpdate(7L)).thenReturn(Optional.of(request));

        service.approve(7L, null);

        assertThat(request.getStatus()).isEqualTo(LeaveRequestStatus.APPROVED);
        verify(leaveService).use(eq(1L), argThat(dto -> dto.type() == LeaveType.MONTHLY && dto.usedOn().equals(TUESDAY)));
    }

    @Test
    void 이미_처리된_신청은_다시_승인할_수_없다() {
        LeaveRequest request = pending(LeaveType.MONTHLY, TUESDAY, TUESDAY);
        request.setStatus(LeaveRequestStatus.APPROVED);
        when(requestRepository.findForUpdate(7L)).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> service.approve(7L, null))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        verifyNoInteractions(leaveService);
    }

    @Test
    void 다른_사람의_신청은_취소할_수_없다() {
        when(requestRepository.findForUpdate(7L)).thenReturn(Optional.of(pending(LeaveType.MONTHLY, TUESDAY, TUESDAY)));

        assertThatThrownBy(() -> service.cancel(2L, 7L))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
    }
}
