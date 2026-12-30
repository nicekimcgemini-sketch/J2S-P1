package com.j2s.attendance.controller;

import com.j2s.attendance.dto.*;
import com.j2s.attendance.service.LeaveKioskAuthService;
import com.j2s.attendance.service.LeaveRequestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 현장 PC의 휴가 등록 화면. IpWhitelistFilter 가 허용 IP 로 제한하고,
 * 로그인 외의 요청은 PIN 인증으로 받은 토큰이 있어야 한다. 항상 토큰 주인의 데이터만 다룬다.
 */
@RestController
@RequestMapping("/api/kiosk/leaves")
@RequiredArgsConstructor
public class LeaveKioskController {

    private static final String TOKEN = "X-Leave-Token";

    private final LeaveKioskAuthService authService;
    private final LeaveRequestService requestService;

    @PostMapping("/login")
    public ResponseEntity<LeaveKioskSessionDto> login(@Valid @RequestBody LeaveKioskLoginRequestDto request) {
        return ResponseEntity.ok(authService.login(request.employeeNo(), request.pin()));
    }

    @PostMapping("/pin")
    public ResponseEntity<Void> changePin(@RequestHeader(value = TOKEN, required = false) String token,
                                          @Valid @RequestBody LeavePinChangeRequestDto request) {
        authService.changePin(token, request.newPin());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(value = TOKEN, required = false) String token) {
        authService.logout(token);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public ResponseEntity<LeaveKioskOverviewDto> me(@RequestHeader(value = TOKEN, required = false) String token) {
        return ResponseEntity.ok(requestService.overview(authService.requireWorker(token)));
    }

    @PostMapping("/requests")
    public ResponseEntity<LeaveRequestDto> apply(@RequestHeader(value = TOKEN, required = false) String token,
                                                 @Valid @RequestBody LeaveApplyRequestDto request) {
        Long workerId = authService.requireWorker(token);
        return ResponseEntity.status(HttpStatus.CREATED).body(requestService.apply(workerId, request));
    }

    @DeleteMapping("/requests/{id}")
    public ResponseEntity<Void> cancel(@RequestHeader(value = TOKEN, required = false) String token,
                                       @PathVariable Long id) {
        requestService.cancel(authService.requireWorker(token), id);
        return ResponseEntity.noContent().build();
    }
}
