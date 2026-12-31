package com.j2s.attendance.controller;

import com.j2s.attendance.dto.AttendanceLogDto;
import com.j2s.attendance.dto.DailyAttendanceDto;
import com.j2s.attendance.dto.HolidayRequestDto;
import com.j2s.attendance.entity.Device;
import com.j2s.attendance.entity.DeviceStatus;
import com.j2s.attendance.entity.Holiday;
import com.j2s.attendance.entity.IpWhitelist;
import com.j2s.attendance.service.AttendanceService;
import com.j2s.attendance.service.DailyAttendanceService;
import com.j2s.attendance.service.DeviceService;
import com.j2s.attendance.service.HolidayService;
import com.j2s.attendance.service.IpWhitelistService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 관리자 화면 전용 API (파트장 ROLE_ADMIN 또는 AA ROLE_AA 필요)
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'AA')")
public class AdminController {

    private final DeviceService deviceService;
    private final AttendanceService attendanceService;
    private final IpWhitelistService ipWhitelistService;
    private final DailyAttendanceService dailyAttendanceService;
    private final HolidayService holidayService;

    // 허용 IP 목록 조회
    @GetMapping("/ip-whitelist")
    public ResponseEntity<List<IpWhitelist>> getIpWhitelist() {
        return ResponseEntity.ok(ipWhitelistService.getAll());
    }

    // 허용 IP 추가
    @PostMapping("/ip-whitelist")
    public ResponseEntity<IpWhitelist> addIpWhitelist(@RequestBody IpWhitelistRequest request) {
        return ResponseEntity.ok(ipWhitelistService.add(request.ipAddress(), request.description()));
    }

    // 허용 IP 삭제
    @DeleteMapping("/ip-whitelist/{id}")
    public ResponseEntity<Void> removeIpWhitelist(@PathVariable Long id) {
        ipWhitelistService.remove(id);
        return ResponseEntity.noContent().build();
    }

    public record IpWhitelistRequest(String ipAddress, String description) {}

    // 휴일 목록 조회 (year 생략 시 전체)
    @GetMapping("/holidays")
    public ResponseEntity<List<Holiday>> getHolidays(@RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(holidayService.getAll(year));
    }

    // 휴일 등록
    @PostMapping("/holidays")
    public ResponseEntity<Holiday> addHoliday(@Valid @RequestBody HolidayRequestDto request) {
        return ResponseEntity.status(201).body(holidayService.add(request.getDate(), request.getName()));
    }

    // 휴일 삭제
    @DeleteMapping("/holidays/{id}")
    public ResponseEntity<Void> removeHoliday(@PathVariable Long id) {
        holidayService.remove(id);
        return ResponseEntity.noContent().build();
    }

    // 전체 기기 목록 조회
    @GetMapping("/devices")
    public ResponseEntity<List<Device>> getAllDevices() {
        return ResponseEntity.ok(deviceService.getAllDevices());
    }

    // 승인 대기 기기 목록
    @GetMapping("/devices/pending")
    public ResponseEntity<List<Device>> getPendingDevices() {
        return ResponseEntity.ok(deviceService.getPendingDevices());
    }

    // 기기 상태 변경 (APPROVED / REVOKED)
    @PatchMapping("/devices/{id}/status")
    public ResponseEntity<Device> updateDeviceStatus(
            @PathVariable Long id,
            @RequestParam DeviceStatus status) {
        return ResponseEntity.ok(deviceService.updateDeviceStatus(id, status));
    }

    // 기기 삭제
    @DeleteMapping("/devices/{id}")
    public ResponseEntity<Void> deleteDevice(@PathVariable Long id) {
        deviceService.deleteDevice(id);
        return ResponseEntity.noContent().build();
    }

    // 기간/직원 조건별 출퇴근 로그 조회. startDate/endDate 를 생략하면 오늘 하루로 조회한다.
    @GetMapping("/attendance/logs")
    public ResponseEntity<List<AttendanceLogDto>> getLogs(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String employeeNo,
            @RequestParam(required = false) String name) {
        LocalDate today = LocalDate.now();
        LocalDate resolvedStart = startDate != null ? startDate : (endDate != null ? endDate : today);
        LocalDate resolvedEnd = endDate != null ? endDate : (startDate != null ? startDate : today);
        return ResponseEntity.ok(attendanceService.getLogs(resolvedStart, resolvedEnd, employeeNo, name));
    }

    // 일별 근태 요약 (작업자 × 날짜). 기간을 생략하면 이번 달 1일 ~ 오늘
    @GetMapping("/attendance/daily")
    public ResponseEntity<List<DailyAttendanceDto>> getDailySummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String employeeNo,
            @RequestParam(required = false) String name) {
        LocalDate today = LocalDate.now();
        LocalDate resolvedStart = startDate != null ? startDate : today.withDayOfMonth(1);
        LocalDate resolvedEnd = endDate != null ? endDate : today;
        return ResponseEntity.ok(dailyAttendanceService.getDailySummary(resolvedStart, resolvedEnd, employeeNo, name));
    }

    // 출퇴근 기록 삭제
    @DeleteMapping("/attendance/logs/{id}")
    public ResponseEntity<Void> deleteLog(@PathVariable Long id) {
        attendanceService.deleteLog(id);
        return ResponseEntity.noContent().build();
    }
}
