package com.j2s.attendance.dto;

import jakarta.validation.constraints.NotNull;

import java.util.Set;

public record AaApprovalsRequestDto(@NotNull(message = "승인을 맡길 직원 목록이 필요합니다.") Set<Long> workerIds) {
}
