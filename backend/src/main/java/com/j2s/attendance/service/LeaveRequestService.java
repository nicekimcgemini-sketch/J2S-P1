package com.j2s.attendance.service;

import com.j2s.attendance.dto.CondolenceLeaveRequestDto;
import com.j2s.attendance.dto.LeaveApplyRequestDto;
import com.j2s.attendance.dto.LeaveHistoryDto;
import com.j2s.attendance.dto.LeaveKioskOverviewDto;
import com.j2s.attendance.dto.LeaveRequestDto;
import com.j2s.attendance.dto.LeaveUsageRequestDto;
import com.j2s.attendance.entity.LeaveRequest;
import com.j2s.attendance.entity.LeaveRequestStatus;
import com.j2s.attendance.entity.LeaveType;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.repository.LeaveRequestRepository;
import com.j2s.attendance.repository.WorkerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 직원의 휴가 신청과 관리자 승인. 신청할 때 미리 검증하지만 차감은 하지 않고,
 * 승인할 때 {@link LeaveService} 의 사용 등록을 그대로 거치므로 휴가 규칙은 한 곳에만 있다.
 */
@Service
@RequiredArgsConstructor
public class LeaveRequestService {

    static final String PART_LEADER = "admin";

    private final LeaveRequestRepository requestRepository;
    private final WorkerRepository workerRepository;
    private final LeaveService leaveService;
    private final AaService aaService;
    private final Clock clock;

    // --- 직원 ---

    @Transactional(readOnly = true)
    public LeaveKioskOverviewDto overview(Long workerId) {
        LocalDate thisYear = LocalDate.now(clock).withDayOfYear(1);
        List<LeaveRequestDto> requests = requestRepository.findTop20ByWorkerIdAndStatusInOrderByIdDesc(workerId,
                        List.of(LeaveRequestStatus.PENDING, LeaveRequestStatus.REJECTED)).stream()
                .map(LeaveRequestDto::from)
                .toList();
        List<LeaveHistoryDto.UsageItem> usages = leaveService.historyOf(workerId, null).usages().stream()
                .filter(usage -> !usage.usedOn().isBefore(thisYear))
                .toList();
        return new LeaveKioskOverviewDto(leaveService.balanceOf(workerId, thisYear.getYear()), requests, usages);
    }

    @Transactional
    public LeaveRequestDto apply(Long workerId, LeaveApplyRequestDto dto) {
        Worker worker = workerRepository.findById(workerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 작업자입니다."));
        if (!worker.hasLeaveProfile()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "입사일이 등록되지 않았습니다. 관리자에게 문의해주세요.");
        }
        List<LeaveRequest> pending = requestRepository.findByWorkerIdAndStatus(workerId, LeaveRequestStatus.PENDING);
        boolean condolence = dto.type() == LeaveType.CONDOLENCE;
        List<LocalDate> dates = condolence ? checkCondolence(workerId, dto) : checkGranted(workerId, dto, pending);
        LocalDate first = dates.get(0);
        LocalDate last = dates.get(dates.size() - 1);

        if (pending.stream().anyMatch(r -> !r.getStartOn().isAfter(last) && !r.getEndOn().isBefore(first))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "같은 날짜에 승인 대기 중인 신청이 있습니다.");
        }
        return LeaveRequestDto.from(requestRepository.save(LeaveRequest.builder()
                .worker(worker)
                .type(dto.type())
                .startOn(first)
                .endOn(last)
                .days(dates.size())
                .reason(condolence ? dto.reason() : null)
                .occurredOn(condolence ? dto.occurredOn() : null)
                .note(dto.note() == null || dto.note().isBlank() ? null : dto.note().trim())
                .status(LeaveRequestStatus.PENDING)
                .build()));
    }

    /** 경조휴가는 갑자기 생겨 나중에 신청하는 경우가 있어 지난 날짜도 받는다 */
    private List<LocalDate> checkCondolence(Long workerId, LeaveApplyRequestDto dto) {
        if (dto.reason() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "경조사 사유를 선택해주세요.");
        }
        if (dto.occurredOn() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사유 발생일을 입력해주세요.");
        }
        return leaveService.condolenceDates(workerId, dto.reason(), dto.startOn());
    }

    private List<LocalDate> checkGranted(Long workerId, LeaveApplyRequestDto dto, List<LeaveRequest> pending) {
        if (dto.startOn().isBefore(LocalDate.now(clock))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "지난 날짜는 신청할 수 없습니다. 관리자에게 문의해주세요.");
        }
        int usable = leaveService.countUsable(workerId, dto.type(), dto.startOn());
        // 부여분은 그해 안에서만 쓰므로 같은 해의 대기 건만 뺀다
        long waiting = pending.stream()
                .filter(r -> r.getType() == dto.type() && r.getStartOn().getYear() == dto.startOn().getYear())
                .count();
        if (waiting >= usable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "승인 대기 중인 신청을 빼면 남은 일수가 없습니다.");
        }
        return List.of(dto.startOn());
    }

    /** 승인 전 본인 취소. 승인된 휴가의 취소는 관리자가 한다. */
    @Transactional
    public void cancel(Long workerId, Long requestId) {
        LeaveRequest request = requestRepository.findForUpdate(requestId)
                .filter(r -> r.getWorker().getId().equals(workerId))
                .orElseThrow(this::notFound);
        close(request, LeaveRequestStatus.CANCELED);
    }

    // --- 관리자. approver 는 AA 의 사번이고 파트장이면 null ---

    @Transactional(readOnly = true)
    public List<LeaveRequestDto> getByStatus(LeaveRequestStatus status, String approver) {
        List<LeaveRequest> requests = requestRepository.findByStatusWithWorker(status);
        if (approver != null) {
            Set<Long> mine = aaService.findActive(approver)
                    .map(aa -> aaService.approvableWorkerIds(aa.workerId()))
                    .orElse(Set.of());
            requests = requests.stream().filter(r -> mine.contains(r.getWorker().getId())).toList();
        }
        return requests.stream().map(LeaveRequestDto::from).toList();
    }

    /** 승인 시점의 잔여·날짜로 다시 검증한다. 쓸 수 없게 됐으면 오류를 내고 신청은 대기 상태로 남는다. */
    @Transactional
    public LeaveRequestDto approve(Long requestId, String approver) {
        LeaveRequest request = findForDecision(requestId, approver);
        close(request, LeaveRequestStatus.APPROVED);

        Long workerId = request.getWorker().getId();
        if (request.getType() == LeaveType.CONDOLENCE) {
            leaveService.useCondolence(workerId, new CondolenceLeaveRequestDto(
                    request.getReason(), request.getOccurredOn(), request.getStartOn()));
        } else {
            leaveService.use(workerId, new LeaveUsageRequestDto(
                    request.getType(), request.getStartOn(), request.getNote()));
        }
        return LeaveRequestDto.from(request);
    }

    @Transactional
    public LeaveRequestDto reject(Long requestId, String reason, String approver) {
        LeaveRequest request = findForDecision(requestId, approver);
        close(request, LeaveRequestStatus.REJECTED);
        request.setRejectReason(reason.trim());
        return LeaveRequestDto.from(request);
    }

    private LeaveRequest findForDecision(Long requestId, String approver) {
        LeaveRequest request = requestRepository.findForUpdate(requestId).orElseThrow(this::notFound);
        aaService.requireCanApprove(approver, request.getWorker().getId());
        request.setDecidedBy(approver == null ? PART_LEADER : approver);
        return request;
    }

    private void close(LeaveRequest request, LeaveRequestStatus status) {
        if (request.getStatus() != LeaveRequestStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 처리된 신청입니다.");
        }
        request.setStatus(status);
        request.setDecidedAt(LocalDateTime.now(clock));
        requestRepository.save(request);
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 신청입니다.");
    }
}
