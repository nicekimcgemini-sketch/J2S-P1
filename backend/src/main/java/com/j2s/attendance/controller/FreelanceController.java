package com.j2s.attendance.controller;

import com.j2s.attendance.dto.AbsenceRequestDto;
import com.j2s.attendance.dto.CondolenceLeaveRequestDto;
import com.j2s.attendance.dto.FreelancerRequestDto;
import com.j2s.attendance.dto.LeaveBalanceDto;
import com.j2s.attendance.dto.LeaveGrantRunDto;
import com.j2s.attendance.dto.LeaveHistoryDto;
import com.j2s.attendance.dto.LeaveUsageRequestDto;
import com.j2s.attendance.entity.Absence;
import com.j2s.attendance.entity.CondolenceEvent;
import com.j2s.attendance.entity.Freelancer;
import com.j2s.attendance.entity.LeaveUsage;
import com.j2s.attendance.service.FreelanceLeaveService;
import com.j2s.attendance.service.FreelancerService;
import com.j2s.attendance.service.LeaveGrantService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 프리랜서 휴가 관리 (관리자 전용 — {@code /api/admin/**} 는 SecurityConfig 가 ROLE_ADMIN 으로 막는다).
 */
@RestController
@RequestMapping("/api/admin/freelancers")
@RequiredArgsConstructor
public class FreelanceController {

    private final FreelancerService freelancerService;
    private final FreelanceLeaveService leaveService;
    private final LeaveGrantService grantService;

    // --- 인원 ---

    @GetMapping
    public ResponseEntity<List<Freelancer>> getAll() {
        return ResponseEntity.ok(freelancerService.getAll());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Freelancer> get(@PathVariable Long id) {
        return ResponseEntity.ok(freelancerService.get(id));
    }

    @PostMapping
    public ResponseEntity<Freelancer> create(@Valid @RequestBody FreelancerRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(freelancerService.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Freelancer> update(@PathVariable Long id, @Valid @RequestBody FreelancerRequestDto request) {
        return ResponseEntity.ok(freelancerService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        freelancerService.delete(id);
        return ResponseEntity.noContent().build();
    }

    // --- 결근 ---

    @GetMapping("/{id}/absences")
    public ResponseEntity<List<Absence>> getAbsences(@PathVariable Long id) {
        return ResponseEntity.ok(freelancerService.getAbsences(id));
    }

    @PostMapping("/{id}/absences")
    public ResponseEntity<Absence> addAbsence(@PathVariable Long id, @Valid @RequestBody AbsenceRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(freelancerService.addAbsence(id, request));
    }

    @DeleteMapping("/{id}/absences")
    public ResponseEntity<Void> removeAbsence(@PathVariable Long id,
                                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        freelancerService.removeAbsence(id, date);
        return ResponseEntity.noContent().build();
    }

    // --- 휴가 사용 ---

    @PostMapping("/{id}/leaves")
    public ResponseEntity<LeaveUsage> use(@PathVariable Long id, @Valid @RequestBody LeaveUsageRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(leaveService.use(id, request));
    }

    @DeleteMapping("/{id}/leaves")
    public ResponseEntity<Void> cancel(@PathVariable Long id,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        leaveService.cancel(id, date);
        return ResponseEntity.noContent().build();
    }

    // --- 경조휴가 ---

    @GetMapping("/{id}/condolence-leaves")
    public ResponseEntity<List<CondolenceEvent>> getCondolenceEvents(@PathVariable Long id) {
        return ResponseEntity.ok(leaveService.getCondolenceEvents(id));
    }

    @PostMapping("/{id}/condolence-leaves")
    public ResponseEntity<List<LeaveUsage>> useCondolence(@PathVariable Long id,
                                                          @Valid @RequestBody CondolenceLeaveRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(leaveService.useCondolence(id, request));
    }

    @PostMapping("/{id}/condolence-leaves/{eventId}/days")
    public ResponseEntity<LeaveUsage> addCondolenceDay(@PathVariable Long id, @PathVariable Long eventId,
                                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.status(HttpStatus.CREATED).body(leaveService.addCondolenceDay(id, eventId, date));
    }

    // --- 현황·이력 ---

    @GetMapping("/leave-balances")
    public ResponseEntity<List<LeaveBalanceDto>> getBalances(@RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(leaveService.balances(yearOrNow(year)));
    }

    @GetMapping("/{id}/leave-balance")
    public ResponseEntity<LeaveBalanceDto> getBalance(@PathVariable Long id,
                                                      @RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(leaveService.balanceOf(id, yearOrNow(year)));
    }

    /** year 를 생략하면 전체 기간 */
    @GetMapping("/{id}/leave-history")
    public ResponseEntity<LeaveHistoryDto> getHistory(@PathVariable Long id,
                                                      @RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(leaveService.historyOf(id, year));
    }

    /** 부여·소멸 일괄 처리. 같은 날짜로 여러 번 실행해도 중복 부여하지 않는다. */
    @PostMapping("/leave-grants/run")
    public ResponseEntity<LeaveGrantRunDto> runGrants(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return ResponseEntity.ok(grantService.run(asOf == null ? LocalDate.now() : asOf));
    }

    private int yearOrNow(Integer year) {
        return year == null ? LocalDate.now().getYear() : year;
    }
}
