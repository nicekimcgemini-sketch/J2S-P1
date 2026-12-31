package com.j2s.attendance.controller;

import com.j2s.attendance.dto.AbsenceRequestDto;
import com.j2s.attendance.dto.CondolenceLeaveRequestDto;
import com.j2s.attendance.dto.LeaveBalanceDto;
import com.j2s.attendance.dto.LeaveGrantRunDto;
import com.j2s.attendance.dto.LeaveHistoryDto;
import com.j2s.attendance.dto.LeavePinStatusDto;
import com.j2s.attendance.dto.LeaveProfileRequestDto;
import com.j2s.attendance.dto.LeaveRejectRequestDto;
import com.j2s.attendance.dto.LeaveRequestDto;
import com.j2s.attendance.dto.LeaveUsageRequestDto;
import com.j2s.attendance.entity.Absence;
import com.j2s.attendance.entity.CondolenceEvent;
import com.j2s.attendance.entity.LeaveRequestStatus;
import com.j2s.attendance.entity.LeaveUsage;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.filter.AaSessionFilter;
import com.j2s.attendance.service.AaService;
import com.j2s.attendance.service.LeaveGrantService;
import com.j2s.attendance.service.LeaveKioskAuthService;
import com.j2s.attendance.service.LeaveMemberService;
import com.j2s.attendance.service.LeaveRequestService;
import com.j2s.attendance.service.LeaveService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 휴가관리 (파트장·AA — {@code /api/admin/**} 는 SecurityConfig 가 막는다).
 *
 * <p>휴가를 확정하거나 되돌리는 요청(승인·반려·직접 등록·취소·초기화)은 AA 라면 맡은 AP 에게만 할 수 있다.
 *
 * <p>대상 명부는 기기관리와 같은 작업자다. {@code {id}} 는 작업자 id.
 */
@RestController
@RequestMapping("/api/admin/leaves")
@RequiredArgsConstructor
public class LeaveController {

    private final LeaveMemberService memberService;
    private final LeaveService leaveService;
    private final LeaveGrantService grantService;
    private final LeaveRequestService requestService;
    private final LeaveKioskAuthService kioskAuthService;
    private final AaService aaService;

    // --- 명부 ---

    /** 기기관리에 등록된 작업자 전원 (입사일 미입력자 포함) */
    @GetMapping("/members")
    public ResponseEntity<List<Worker>> getMembers() {
        return ResponseEntity.ok(memberService.getAll());
    }

    @GetMapping("/members/{id}")
    public ResponseEntity<Worker> getMember(@PathVariable Long id) {
        return ResponseEntity.ok(memberService.get(id));
    }

    /** 입사일·퇴사일 설정 — 입사일이 채워져야 휴가 부여 대상이 된다 */
    @PutMapping("/members/{id}/profile")
    public ResponseEntity<Worker> setProfile(@PathVariable Long id,
                                             @Valid @RequestBody LeaveProfileRequestDto request) {
        return ResponseEntity.ok(memberService.setProfile(id, request));
    }

    /** 휴가 기록 초기화 — 부여·사용·경조사·결근을 지우고 입사일·퇴사일을 비운다 (작업자는 남는다) */
    @DeleteMapping("/members/{id}/leave-data")
    public ResponseEntity<Void> resetLeaveData(@PathVariable Long id, Authentication authentication) {
        aaService.requireCanApprove(approver(authentication), id);
        memberService.resetLeaveData(id);
        return ResponseEntity.noContent().build();
    }

    // --- 현장 PC 휴가 등록용 PIN ---

    @GetMapping("/members/{id}/pin")
    public ResponseEntity<LeavePinStatusDto> getPinStatus(@PathVariable Long id) {
        return ResponseEntity.ok(kioskAuthService.pinStatus(id));
    }

    /** 임시 PIN 발급·초기화. 응답의 pin 은 다시 조회할 수 없다 */
    @PostMapping("/members/{id}/pin")
    public ResponseEntity<Map<String, String>> issuePin(@PathVariable Long id) {
        return ResponseEntity.ok(Map.of("pin", kioskAuthService.issueTemporaryPin(id)));
    }

    // --- 직원 신청 승인 ---

    /** AA 에게는 승인을 맡은 AP 의 신청만 보인다 */
    @GetMapping("/requests")
    public ResponseEntity<List<LeaveRequestDto>> getRequests(
            @RequestParam(defaultValue = "PENDING") LeaveRequestStatus status, Authentication authentication) {
        return ResponseEntity.ok(requestService.getByStatus(status, approver(authentication)));
    }

    @PostMapping("/requests/{requestId}/approve")
    public ResponseEntity<LeaveRequestDto> approve(@PathVariable Long requestId, Authentication authentication) {
        return ResponseEntity.ok(requestService.approve(requestId, approver(authentication)));
    }

    @PostMapping("/requests/{requestId}/reject")
    public ResponseEntity<LeaveRequestDto> reject(@PathVariable Long requestId,
                                                  @Valid @RequestBody LeaveRejectRequestDto request,
                                                  Authentication authentication) {
        return ResponseEntity.ok(requestService.reject(requestId, request.reason(), approver(authentication)));
    }

    // --- 결근 ---

    @GetMapping("/members/{id}/absences")
    public ResponseEntity<List<Absence>> getAbsences(@PathVariable Long id) {
        return ResponseEntity.ok(memberService.getAbsences(id));
    }

    @PostMapping("/members/{id}/absences")
    public ResponseEntity<Absence> addAbsence(@PathVariable Long id, @Valid @RequestBody AbsenceRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(memberService.addAbsence(id, request));
    }

    @DeleteMapping("/members/{id}/absences")
    public ResponseEntity<Void> removeAbsence(@PathVariable Long id,
                                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        memberService.removeAbsence(id, date);
        return ResponseEntity.noContent().build();
    }

    // --- 휴가 사용 ---

    @PostMapping("/members/{id}/usages")
    public ResponseEntity<LeaveUsage> use(@PathVariable Long id, @Valid @RequestBody LeaveUsageRequestDto request,
                                          Authentication authentication) {
        aaService.requireCanApprove(approver(authentication), id);
        return ResponseEntity.status(HttpStatus.CREATED).body(leaveService.use(id, request));
    }

    @DeleteMapping("/members/{id}/usages")
    public ResponseEntity<Void> cancel(@PathVariable Long id,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                       Authentication authentication) {
        aaService.requireCanApprove(approver(authentication), id);
        leaveService.cancel(id, date);
        return ResponseEntity.noContent().build();
    }

    // --- 경조휴가 ---

    @GetMapping("/members/{id}/condolence-events")
    public ResponseEntity<List<CondolenceEvent>> getCondolenceEvents(@PathVariable Long id) {
        return ResponseEntity.ok(leaveService.getCondolenceEvents(id));
    }

    @PostMapping("/members/{id}/condolence-events")
    public ResponseEntity<List<LeaveUsage>> useCondolence(@PathVariable Long id,
                                                          @Valid @RequestBody CondolenceLeaveRequestDto request,
                                                          Authentication authentication) {
        aaService.requireCanApprove(approver(authentication), id);
        return ResponseEntity.status(HttpStatus.CREATED).body(leaveService.useCondolence(id, request));
    }

    @PostMapping("/members/{id}/condolence-events/{eventId}/days")
    public ResponseEntity<LeaveUsage> addCondolenceDay(@PathVariable Long id, @PathVariable Long eventId,
                                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                                       Authentication authentication) {
        aaService.requireCanApprove(approver(authentication), id);
        return ResponseEntity.status(HttpStatus.CREATED).body(leaveService.addCondolenceDay(id, eventId, date));
    }

    // --- 현황·이력 ---

    @GetMapping("/balances")
    public ResponseEntity<List<LeaveBalanceDto>> getBalances(@RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(leaveService.balances(yearOrNow(year)));
    }

    @GetMapping("/members/{id}/balance")
    public ResponseEntity<LeaveBalanceDto> getBalance(@PathVariable Long id,
                                                      @RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(leaveService.balanceOf(id, yearOrNow(year)));
    }

    /** year 를 생략하면 전체 기간 */
    @GetMapping("/members/{id}/history")
    public ResponseEntity<LeaveHistoryDto> getHistory(@PathVariable Long id,
                                                      @RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(leaveService.historyOf(id, year));
    }

    /**
     * 부여·소멸 일괄 처리. 평소에는 매일 자동으로 실행된다. 같은 날짜로 여러 번 실행해도 중복 부여하지 않는다.
     * 미래 날짜를 받으면 아직 발생하지 않은 휴가까지 잔여로 잡히므로 거부한다.
     */
    @PostMapping("/grants/run")
    public ResponseEntity<LeaveGrantRunDto> runGrants(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        LocalDate today = LocalDate.now();
        if (asOf != null && asOf.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "기준일은 오늘까지만 선택할 수 있습니다.");
        }
        return ResponseEntity.ok(grantService.run(asOf == null ? today : asOf));
    }

    /** AA 면 사번, 파트장이면 null */
    private static String approver(Authentication authentication) {
        return AaSessionFilter.isAa(authentication) ? authentication.getName() : null;
    }

    private int yearOrNow(Integer year) {
        return year == null ? LocalDate.now().getYear() : year;
    }
}
