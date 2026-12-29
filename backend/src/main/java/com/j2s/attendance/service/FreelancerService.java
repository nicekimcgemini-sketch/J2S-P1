package com.j2s.attendance.service;

import com.j2s.attendance.dto.AbsenceRequestDto;
import com.j2s.attendance.dto.FreelancerRequestDto;
import com.j2s.attendance.entity.Absence;
import com.j2s.attendance.entity.Freelancer;
import com.j2s.attendance.repository.AbsenceRepository;
import com.j2s.attendance.repository.CondolenceEventRepository;
import com.j2s.attendance.repository.FreelancerRepository;
import com.j2s.attendance.repository.LeaveGrantRepository;
import com.j2s.attendance.repository.LeaveUsageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

/** 프리랜서 인원과 결근 관리. */
@Service
@RequiredArgsConstructor
public class FreelancerService {

    private final FreelancerRepository freelancerRepository;
    private final AbsenceRepository absenceRepository;
    private final LeaveUsageRepository usageRepository;
    private final LeaveGrantRepository grantRepository;
    private final CondolenceEventRepository condolenceEventRepository;
    private final BusinessDayCalendar calendar;

    @Transactional(readOnly = true)
    public List<Freelancer> getAll() {
        return freelancerRepository.findAllByOrderByJoinedOnAscIdAsc();
    }

    @Transactional(readOnly = true)
    public Freelancer get(Long id) {
        return freelancerRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 인원입니다."));
    }

    @Transactional
    public Freelancer create(FreelancerRequestDto request) {
        validateDates(request);
        return freelancerRepository.save(Freelancer.builder()
                .name(request.name().trim())
                .joinedOn(request.joinedOn())
                .resignedOn(request.resignedOn())
                .build());
    }

    @Transactional
    public Freelancer update(Long id, FreelancerRequestDto request) {
        validateDates(request);
        Freelancer freelancer = get(id);
        freelancer.setName(request.name().trim());
        freelancer.setJoinedOn(request.joinedOn());
        freelancer.setResignedOn(request.resignedOn());
        return freelancerRepository.save(freelancer);
    }

    /** 휴가·결근 기록까지 모두 지운다. 사용 기록이 부여 건을 참조하므로 사용 → 부여 → 경조사 순서로 지운다. */
    @Transactional
    public void delete(Long id) {
        Freelancer freelancer = get(id);
        usageRepository.deleteByFreelancerId(freelancer.getId());
        grantRepository.deleteByFreelancerId(freelancer.getId());
        condolenceEventRepository.deleteByFreelancerId(freelancer.getId());
        absenceRepository.deleteByFreelancerId(freelancer.getId());
        freelancerRepository.delete(freelancer);
    }

    private void validateDates(FreelancerRequestDto request) {
        if (request.resignedOn() != null && request.resignedOn().isBefore(request.joinedOn())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "퇴사일은 입사일보다 앞설 수 없습니다.");
        }
    }

    // --- 결근 ---

    @Transactional(readOnly = true)
    public List<Absence> getAbsences(Long freelancerId) {
        get(freelancerId);
        return absenceRepository.findByFreelancerIdOrderByAbsentOnDesc(freelancerId);
    }

    /** 결근 1일 등록. 월차 부여에는 영향을 주지 않고 기록으로만 남는다. */
    @Transactional
    public Absence addAbsence(Long freelancerId, AbsenceRequestDto request) {
        Freelancer freelancer = get(freelancerId);
        LocalDate absentOn = request.absentOn();

        if (!freelancer.isEmployedOn(absentOn)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "재직 기간이 아닌 날짜입니다.");
        }
        if (!calendar.isBusinessDay(absentOn, calendar.holidaysBetween(absentOn, absentOn))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "주말·휴일에는 결근을 등록할 수 없습니다.");
        }
        if (absenceRepository.existsByFreelancerIdAndAbsentOn(freelancerId, absentOn)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 등록된 결근일입니다.");
        }
        if (usageRepository.existsByFreelancerIdAndUsedOn(freelancerId, absentOn)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "같은 날짜에 휴가 사용 기록이 있습니다. 휴가 사용을 먼저 취소해주세요.");
        }
        return absenceRepository.save(Absence.builder()
                .freelancer(freelancer)
                .absentOn(absentOn)
                .note(request.note())
                .build());
    }

    @Transactional
    public void removeAbsence(Long freelancerId, LocalDate absentOn) {
        get(freelancerId);
        Absence absence = absenceRepository.findByFreelancerIdAndAbsentOn(freelancerId, absentOn)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "등록되지 않은 결근일입니다."));
        absenceRepository.delete(absence);
    }
}
