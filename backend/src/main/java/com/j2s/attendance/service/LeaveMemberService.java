package com.j2s.attendance.service;

import com.j2s.attendance.dto.AbsenceRequestDto;
import com.j2s.attendance.dto.LeaveProfileRequestDto;
import com.j2s.attendance.entity.Absence;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.repository.AbsenceRepository;
import com.j2s.attendance.repository.CondolenceEventRepository;
import com.j2s.attendance.repository.LeaveGrantRepository;
import com.j2s.attendance.repository.LeaveRequestRepository;
import com.j2s.attendance.repository.LeaveUsageRepository;
import com.j2s.attendance.repository.WorkerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

/**
 * 휴가 대상자(작업자)의 입사일·퇴사일과 결근 관리.
 *
 * <p>명부는 기기관리와 같은 {@link Worker} 를 쓴다 — 작업자는 모바일에서 기기를 등록할 때 만들어지고,
 * 여기서는 새로 만들지 않는다. 관리자가 <b>입사일을 채운 작업자만</b> 월차·여름휴가 부여 대상이 된다.
 */
@Service
@RequiredArgsConstructor
public class LeaveMemberService {

    private final WorkerRepository workerRepository;
    private final AbsenceRepository absenceRepository;
    private final LeaveUsageRepository usageRepository;
    private final LeaveGrantRepository grantRepository;
    private final CondolenceEventRepository condolenceEventRepository;
    private final LeaveRequestRepository requestRepository;
    private final BusinessDayCalendar calendar;

    /** 기기관리에 등록된 작업자 전원 (입사일 미입력자 포함 — 화면에서 채우도록 보여준다) */
    @Transactional(readOnly = true)
    public List<Worker> getAll() {
        return workerRepository.findAllByOrderByJoinedOnAscIdAsc();
    }

    @Transactional(readOnly = true)
    public Worker get(Long workerId) {
        return workerRepository.findById(workerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 작업자입니다."));
    }

    /** 입사일·퇴사일 설정. 입사일이 채워지면 다음 부여 처리부터 휴가 대상이 된다. */
    @Transactional
    public Worker setProfile(Long workerId, LeaveProfileRequestDto request) {
        if (request.resignedOn() != null && request.resignedOn().isBefore(request.joinedOn())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "퇴사일은 입사일보다 앞설 수 없습니다.");
        }
        Worker worker = get(workerId);
        worker.setJoinedOn(request.joinedOn());
        worker.setResignedOn(request.resignedOn());
        return workerRepository.save(worker);
    }

    /**
     * 휴가 기록 초기화 — 신청·부여·사용·경조사·결근을 모두 지우고 입사일·퇴사일을 비운다.
     * 작업자 자체는 기기관리 쪽 명부이므로 지우지 않는다.
     * 사용 기록이 부여 건을 참조하므로 사용 → 부여 → 경조사 순서로 지운다.
     */
    @Transactional
    public void resetLeaveData(Long workerId) {
        Worker worker = get(workerId);
        requestRepository.deleteByWorkerId(workerId);
        usageRepository.deleteByWorkerId(workerId);
        grantRepository.deleteByWorkerId(workerId);
        condolenceEventRepository.deleteByWorkerId(workerId);
        absenceRepository.deleteByWorkerId(workerId);
        worker.setJoinedOn(null);
        worker.setResignedOn(null);
        workerRepository.save(worker);
    }

    // --- 결근 ---

    @Transactional(readOnly = true)
    public List<Absence> getAbsences(Long workerId) {
        get(workerId);
        return absenceRepository.findByWorkerIdOrderByAbsentOnDesc(workerId);
    }

    /** 결근 1일 등록. 월차 부여에는 영향을 주지 않고 기록으로만 남는다. */
    @Transactional
    public Absence addAbsence(Long workerId, AbsenceRequestDto request) {
        Worker worker = get(workerId);
        LocalDate absentOn = request.absentOn();

        if (!worker.hasLeaveProfile()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "입사일을 먼저 입력해주세요.");
        }
        if (!worker.isEmployedOn(absentOn)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "재직 기간이 아닌 날짜입니다.");
        }
        if (!calendar.isBusinessDay(absentOn, calendar.holidaysBetween(absentOn, absentOn))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "주말·휴일에는 결근을 등록할 수 없습니다.");
        }
        if (absenceRepository.existsByWorkerIdAndAbsentOn(workerId, absentOn)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 등록된 결근일입니다.");
        }
        if (usageRepository.existsByWorkerIdAndUsedOn(workerId, absentOn)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "같은 날짜에 휴가 사용 기록이 있습니다. 휴가 사용을 먼저 취소해주세요.");
        }
        return absenceRepository.save(Absence.builder()
                .worker(worker)
                .absentOn(absentOn)
                .note(request.note())
                .build());
    }

    @Transactional
    public void removeAbsence(Long workerId, LocalDate absentOn) {
        get(workerId);
        Absence absence = absenceRepository.findByWorkerIdAndAbsentOn(workerId, absentOn)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "등록되지 않은 결근일입니다."));
        absenceRepository.delete(absence);
    }
}
