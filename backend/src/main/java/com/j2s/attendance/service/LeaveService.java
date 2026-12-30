package com.j2s.attendance.service;

import com.j2s.attendance.dto.CondolenceLeaveRequestDto;
import com.j2s.attendance.dto.LeaveBalanceDto;
import com.j2s.attendance.dto.LeaveHistoryDto;
import com.j2s.attendance.dto.LeaveUsageRequestDto;
import com.j2s.attendance.entity.CondolenceEvent;
import com.j2s.attendance.entity.CondolenceReason;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.entity.GrantStatus;
import com.j2s.attendance.entity.LeaveGrant;
import com.j2s.attendance.entity.LeaveType;
import com.j2s.attendance.entity.LeaveUsage;
import com.j2s.attendance.repository.AbsenceRepository;
import com.j2s.attendance.repository.CondolenceEventRepository;
import com.j2s.attendance.repository.WorkerRepository;
import com.j2s.attendance.repository.LeaveGrantRepository;
import com.j2s.attendance.repository.LeaveUsageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 휴가 사용 등록·취소와 현황 조회. 대상은 기기관리와 같은 작업자 명부({@link Worker})다.
 *
 * <ul>
 *   <li>모든 휴가는 1일 단위다. 한 사람의 같은 날짜에는 휴가가 하나만 있을 수 있다.</li>
 *   <li>월차·여름휴가는 부여된 건({@link LeaveGrant})을 하나 소비한다. 잔여를 넘겨 쓰거나
 *       아직 발생하지 않은 휴가를 미리 쓸 수 없다.</li>
 *   <li>경조휴가는 부여 없이 사유별 인정 일수(영업일) 안에서 쓰고 월차·여름휴가를 깎지 않는다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class LeaveService {

    private final WorkerRepository workerRepository;
    private final LeaveGrantRepository grantRepository;
    private final LeaveUsageRepository usageRepository;
    private final AbsenceRepository absenceRepository;
    private final CondolenceEventRepository condolenceEventRepository;
    private final BusinessDayCalendar calendar;

    // --- 월차·여름휴가 사용 ---

    @Transactional
    public LeaveUsage use(Long workerId, LeaveUsageRequestDto request) {
        if (request.type() == LeaveType.CONDOLENCE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "경조휴가는 경조사 등록으로 신청해주세요.");
        }
        Worker worker = get(workerId);
        LocalDate usedOn = request.usedOn();
        validateUsableDay(worker, usedOn);

        LeaveGrant grant = findConsumableGrants(workerId, request.type(), usedOn).get(0);
        grant.setStatus(GrantStatus.USED);
        grantRepository.save(grant);

        return usageRepository.save(LeaveUsage.builder()
                .worker(worker)
                .type(request.type())
                .usedOn(usedOn)
                .grant(grant)
                .note(request.note())
                .build());
    }

    /** usedOn 에 쓸 수 있는 월차·여름휴가 부여 건수. 쓸 수 없는 날이거나 한 건도 없으면 오류를 낸다 (저장하지 않음) */
    @Transactional(readOnly = true)
    public int countUsable(Long workerId, LeaveType type, LocalDate usedOn) {
        validateUsableDay(get(workerId), usedOn);
        return findConsumableGrants(workerId, type, usedOn).size();
    }

    /** 사용 취소 — 소비했던 부여 건을 미사용으로 되돌린다. 기한이 지난 건이라면 다음 부여 처리에서 소멸된다. */
    @Transactional
    public void cancel(Long workerId, LocalDate usedOn) {
        get(workerId);
        LeaveUsage usage = usageRepository.findByWorkerIdAndUsedOn(workerId, usedOn)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "등록되지 않은 휴가 사용일입니다."));

        LeaveGrant grant = usage.getGrant();
        if (grant != null) {
            grant.setStatus(GrantStatus.AVAILABLE);
            grantRepository.save(grant);
        }
        CondolenceEvent event = usage.getCondolenceEvent();
        usageRepository.delete(usage);

        // 경조사에 남은 사용일이 없으면 경조사 자체도 지운다
        if (event != null) {
            usageRepository.flush();
            if (usageRepository.countByCondolenceEventId(event.getId()) == 0) {
                condolenceEventRepository.delete(event);
            }
        }
    }

    // --- 경조휴가 ---

    /** 사유별 인정 일수만큼 startOn 부터 영업일을 이어서 배정한다. */
    @Transactional
    public List<LeaveUsage> useCondolence(Long workerId, CondolenceLeaveRequestDto request) {
        Worker worker = get(workerId);
        List<LocalDate> dates = condolenceDates(workerId, request.reason(), request.startOn());

        CondolenceEvent event = condolenceEventRepository.save(CondolenceEvent.builder()
                .worker(worker)
                .reason(request.reason())
                .occurredOn(request.occurredOn())
                .build());

        List<LeaveUsage> usages = new ArrayList<>();
        for (LocalDate date : dates) {
            usages.add(usageRepository.save(LeaveUsage.builder()
                    .worker(worker)
                    .type(LeaveType.CONDOLENCE)
                    .usedOn(date)
                    .condolenceEvent(event)
                    .note(request.reason().getLabel())
                    .build()));
        }
        return usages;
    }

    /** 경조휴가로 배정될 날짜들. 하루라도 쓸 수 없는 날이면 오류를 낸다 (저장하지 않음) */
    @Transactional(readOnly = true)
    public List<LocalDate> condolenceDates(Long workerId, CondolenceReason reason, LocalDate startOn) {
        Worker worker = get(workerId);
        int days = reason.getDays();
        Set<LocalDate> holidays = calendar.holidaysBetween(startOn, startOn.plusDays(120));
        List<LocalDate> dates = calendar.nextBusinessDays(startOn, days, holidays);

        if (dates.size() < days) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사용일을 배정할 영업일이 모자랍니다.");
        }
        dates.forEach(date -> validateUsableDay(worker, date));
        return dates;
    }

    /** 이미 등록된 경조사에 하루를 더 붙인다 (나눠 쓰는 경우). 사유별 인정 일수를 넘기면 막는다. */
    @Transactional
    public LeaveUsage addCondolenceDay(Long workerId, Long eventId, LocalDate usedOn) {
        Worker worker = get(workerId);
        CondolenceEvent event = condolenceEventRepository.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 경조사입니다."));
        if (!event.getWorker().getId().equals(workerId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 경조사입니다.");
        }
        int used = usageRepository.countByCondolenceEventId(eventId);
        if (used >= event.getReason().getDays()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "%s 은(는) %d일까지 사용할 수 있습니다.".formatted(event.getReason().getLabel(), event.getReason().getDays()));
        }
        validateUsableDay(worker, usedOn);

        return usageRepository.save(LeaveUsage.builder()
                .worker(worker)
                .type(LeaveType.CONDOLENCE)
                .usedOn(usedOn)
                .condolenceEvent(event)
                .note(event.getReason().getLabel())
                .build());
    }

    @Transactional(readOnly = true)
    public List<CondolenceEvent> getCondolenceEvents(Long workerId) {
        get(workerId);
        return condolenceEventRepository.findByWorkerIdOrderByOccurredOnDescIdDesc(workerId);
    }

    // --- 조회 ---

    @Transactional(readOnly = true)
    public LeaveBalanceDto balanceOf(Long workerId, int year) {
        return balanceOf(get(workerId), year);
    }

    @Transactional(readOnly = true)
    public List<LeaveBalanceDto> balances(int year) {
        return workerRepository.findByJoinedOnIsNotNullOrderByJoinedOnAscIdAsc().stream()
                .map(worker -> balanceOf(worker, year))
                .toList();
    }

    @Transactional(readOnly = true)
    public LeaveHistoryDto historyOf(Long workerId, Integer year) {
        get(workerId);

        List<LeaveHistoryDto.GrantItem> grants = grantRepository.findByWorkerIdOrderByGrantedOnAscIdAsc(workerId).stream()
                .filter(grant -> year == null || grant.getGrantedOn().getYear() == year)
                .map(grant -> new LeaveHistoryDto.GrantItem(grant.getId(), grant.getType(), grant.getGrantedOn(),
                        grant.getExpiresOn(), grant.getTargetMonth(), grant.getStatus(),
                        grant.getExpiryReason(), grant.getExpiredAt()))
                .toList();

        List<LeaveHistoryDto.UsageItem> usages = usageRepository.findByWorkerIdOrderByUsedOnDescIdDesc(workerId).stream()
                .filter(usage -> year == null || usage.getUsedOn().getYear() == year)
                .map(usage -> new LeaveHistoryDto.UsageItem(usage.getId(), usage.getType(), usage.getUsedOn(),
                        usage.getNote(),
                        usage.getCondolenceEvent() == null ? null : usage.getCondolenceEvent().getReason(),
                        usage.getCondolenceEvent() == null ? null : usage.getCondolenceEvent().getOccurredOn()))
                .toList();

        return new LeaveHistoryDto(grants, usages);
    }

    private LeaveBalanceDto balanceOf(Worker worker, int year) {
        List<LeaveGrant> grants = grantRepository.findByWorkerIdOrderByGrantedOnAscIdAsc(worker.getId()).stream()
                .filter(grant -> grant.getGrantedOn().getYear() == year)
                .toList();
        int condolenceUsed = (int) usageRepository.findByWorkerIdAndUsedOnBetween(
                        worker.getId(), LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)).stream()
                .filter(usage -> usage.getType() == LeaveType.CONDOLENCE)
                .count();

        return new LeaveBalanceDto(worker.getId(), worker.getName(), worker.getEmployeeNo(), worker.getJoinedOn(),
                worker.getResignedOn(), year,
                balanceOf(grants, LeaveType.MONTHLY), balanceOf(grants, LeaveType.SUMMER), condolenceUsed);
    }

    private LeaveBalanceDto.Balance balanceOf(List<LeaveGrant> grants, LeaveType type) {
        List<LeaveGrant> ofType = grants.stream().filter(grant -> grant.getType() == type).toList();
        return new LeaveBalanceDto.Balance(
                ofType.size(),
                (int) ofType.stream().filter(grant -> grant.getStatus() == GrantStatus.USED).count(),
                (int) ofType.stream().filter(grant -> grant.getStatus() == GrantStatus.EXPIRED).count(),
                (int) ofType.stream().filter(grant -> grant.getStatus() == GrantStatus.AVAILABLE).count());
    }

    // --- 공통 검증 ---

    private Worker get(Long id) {
        return workerRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 작업자입니다."));
    }

    private void validateUsableDay(Worker worker, LocalDate usedOn) {
        if (!worker.isEmployedOn(usedOn)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "재직 기간이 아닌 날짜입니다.");
        }
        if (!calendar.isBusinessDay(usedOn, calendar.holidaysBetween(usedOn, usedOn))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "주말·휴일에는 휴가를 사용할 수 없습니다.");
        }
        if (usageRepository.existsByWorkerIdAndUsedOn(worker.getId(), usedOn)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "같은 날짜에 이미 등록된 휴가가 있습니다.");
        }
        if (absenceRepository.existsByWorkerIdAndAbsentOn(worker.getId(), usedOn)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "같은 날짜에 결근 기록이 있습니다. 결근을 먼저 취소해주세요.");
        }
    }

    /** 사용일에 쓸 수 있는 부여 건을 오래된 순으로 — 먼저 소멸할 건부터 소비한다. 없으면 오류. */
    private List<LeaveGrant> findConsumableGrants(Long workerId, LeaveType type, LocalDate usedOn) {
        List<LeaveGrant> available = grantRepository
                .findByWorkerIdAndTypeAndStatusOrderByGrantedOnAscIdAsc(workerId, type, GrantStatus.AVAILABLE);

        List<LeaveGrant> consumable = available.stream()
                .filter(grant -> !grant.getGrantedOn().isAfter(usedOn) && !grant.getExpiresOn().isBefore(usedOn))
                .toList();
        if (consumable.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, available.isEmpty()
                    ? "잔여 일수가 없습니다."
                    : "아직 발생하지 않았거나 사용기한이 지난 휴가는 사용할 수 없습니다.");
        }
        return consumable;
    }
}
