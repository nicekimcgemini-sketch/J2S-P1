package com.j2s.attendance.service;

import com.j2s.attendance.dto.LeaveGrantRunDto;
import com.j2s.attendance.entity.*;
import com.j2s.attendance.repository.WorkerRepository;
import com.j2s.attendance.repository.LeaveGrantRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 월차·여름휴가의 부여와 소멸을 한 번에 처리한다. 월차는 전월 재직분에 대해 부여하며
 * 결근은 보지 않는다 (만근 조건 없음 — 결근 기록은 참고용으로만 남는다).
 *
 * <p>매일 자동 실행({@link LeaveAutoGranter})과 관리자 수동 실행이 겹치므로 <b>멱등</b>해야 한다. 부여는
 * (worker, type, grantedOn) 유니크 제약과 사전 검사로 중복을 막고, 소멸은 미사용 건만
 * 상태를 바꾸므로 같은 날짜로 몇 번을 돌려도 결과가 같다.
 *
 * <p>부여를 먼저 하고 소멸을 나중에 한다. 한참 지난 뒤에 실행해도 과거 부여 이력이 남고,
 * 그중 기한이 지난 건은 이어서 소멸 처리된다.
 */
@Service
public class LeaveGrantService {

    private final WorkerRepository workerRepository;
    private final LeaveGrantRepository grantRepository;
    private final BusinessDayCalendar calendar;
    private final LeavePolicy policy;

    /** 시행일 — 이 날짜 이전으로는 부여하지 않는다. 비워 두면 입사일부터 계산한다. */
    private final LocalDate effectiveFrom;

    public LeaveGrantService(WorkerRepository workerRepository,
                             LeaveGrantRepository grantRepository,
                             BusinessDayCalendar calendar,
                             LeavePolicy policy,
                             @Value("${app.freelance-leave.effective-from:}") String effectiveFrom) {
        this.workerRepository = workerRepository;
        this.grantRepository = grantRepository;
        this.calendar = calendar;
        this.policy = policy;
        this.effectiveFrom = (effectiveFrom == null || effectiveFrom.isBlank())
                ? null : LocalDate.parse(effectiveFrom.trim());
    }

    @Transactional
    public LeaveGrantRunDto run(LocalDate asOf) {
        LocalDateTime now = LocalDateTime.now();
        Set<LocalDate> holidays = calendar.allHolidays();

        int monthlyGranted = 0;
        int summerGranted = 0;

        // 입사일이 입력된 작업자만 부여 대상이다
        for (Worker worker : workerRepository.findByJoinedOnIsNotNullOrderByJoinedOnAscIdAsc()) {
            for (LeavePolicy.MonthlyGrant candidate : policy.monthlyGrantCandidates(worker, asOf, holidays)) {
                if (isBeforeEffectiveFrom(candidate.grantedOn())
                        || alreadyGranted(worker, LeaveType.MONTHLY, candidate.grantedOn())) {
                    continue;
                }
                grantRepository.save(newGrant(worker, LeaveType.MONTHLY, candidate.grantedOn(),
                        candidate.targetMonth().atDay(1)));
                monthlyGranted++;
            }

            for (LocalDate grantedOn : policy.summerGrantDates(worker, asOf, holidays)) {
                if (isBeforeEffectiveFrom(grantedOn)
                        || alreadyGranted(worker, LeaveType.SUMMER, grantedOn)) {
                    continue;
                }
                grantRepository.save(newGrant(worker, LeaveType.SUMMER, grantedOn, null));
                summerGranted++;
            }
        }

        int expiredByYearEnd = expire(
                grantRepository.findByStatusAndExpiresOnBefore(GrantStatus.AVAILABLE, asOf),
                ExpiryReason.YEAR_END, now);
        int expiredByResignation = expire(
                grantRepository.findByStatusAndWorker_ResignedOnBefore(GrantStatus.AVAILABLE, asOf),
                ExpiryReason.RESIGNED, now);

        return new LeaveGrantRunDto(asOf, monthlyGranted, summerGranted, expiredByYearEnd, expiredByResignation);
    }

    private boolean isBeforeEffectiveFrom(LocalDate grantedOn) {
        return effectiveFrom != null && grantedOn.isBefore(effectiveFrom);
    }

    private boolean alreadyGranted(Worker worker, LeaveType type, LocalDate grantedOn) {
        return grantRepository.existsByWorkerIdAndTypeAndGrantedOn(worker.getId(), type, grantedOn);
    }

    private LeaveGrant newGrant(Worker worker, LeaveType type, LocalDate grantedOn, LocalDate targetMonth) {
        return LeaveGrant.builder()
                .worker(worker)
                .type(type)
                .grantedOn(grantedOn)
                .expiresOn(LeavePolicy.expiresOn(grantedOn))
                .targetMonth(targetMonth)
                .status(GrantStatus.AVAILABLE)
                .build();
    }

    private int expire(List<LeaveGrant> grants, ExpiryReason reason, LocalDateTime at) {
        int count = 0;
        for (LeaveGrant grant : grants) {
            if (grant.getStatus() != GrantStatus.AVAILABLE) {
                continue;
            }
            grant.expire(reason, at);
            grantRepository.save(grant);
            count++;
        }
        return count;
    }
}
