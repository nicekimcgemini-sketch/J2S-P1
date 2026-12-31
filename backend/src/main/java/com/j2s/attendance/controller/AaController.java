package com.j2s.attendance.controller;

import com.j2s.attendance.dto.AaApprovalsRequestDto;
import com.j2s.attendance.dto.AaDto;
import com.j2s.attendance.service.AaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** AA 지정과 휴가 승인 담당 — 파트장 전용({@code /api/admin/aa/**} 는 SecurityConfig 가 ROLE_ADMIN 으로 막는다) */
@RestController
@RequestMapping("/api/admin/aa")
@RequiredArgsConstructor
public class AaController {

    private final AaService aaService;

    @GetMapping
    public ResponseEntity<List<AaDto>> getAll() {
        return ResponseEntity.ok(aaService.getAll());
    }

    /** AA 지정. 응답의 임시 비밀번호는 다시 조회할 수 없다 */
    @PostMapping("/{workerId}")
    public ResponseEntity<Map<String, String>> designate(@PathVariable Long workerId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("password", aaService.designate(workerId)));
    }

    @PostMapping("/{workerId}/password")
    public ResponseEntity<Map<String, String>> resetPassword(@PathVariable Long workerId) {
        return ResponseEntity.ok(Map.of("password", aaService.resetPassword(workerId)));
    }

    @PutMapping("/{workerId}/approvals")
    public ResponseEntity<Void> setApprovals(@PathVariable Long workerId, @Valid @RequestBody AaApprovalsRequestDto request) {
        aaService.setApprovals(workerId, request.workerIds());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{workerId}")
    public ResponseEntity<Void> revoke(@PathVariable Long workerId) {
        aaService.revoke(workerId);
        return ResponseEntity.noContent().build();
    }
}
