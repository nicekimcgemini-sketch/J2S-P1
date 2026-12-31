package com.j2s.attendance.dto;

import java.util.List;

/** AA 한 명과 그가 휴가 승인을 맡은 AP 목록 */
public record AaDto(Long workerId, String name, String employeeNo, boolean mustChangePassword, boolean locked,
                    List<Long> approvalWorkerIds) {
}
