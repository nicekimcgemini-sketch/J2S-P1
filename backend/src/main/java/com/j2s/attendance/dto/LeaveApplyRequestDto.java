package com.j2s.attendance.dto;

import com.j2s.attendance.entity.CondolenceReason;
import com.j2s.attendance.entity.LeaveType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** 직원의 휴가 신청. reason·occurredOn 은 경조휴가일 때만 쓴다. */
public record LeaveApplyRequestDto(
        @NotNull(message = "휴가 종류를 선택해주세요.")
        LeaveType type,

        @NotNull(message = "사용일을 입력해주세요.")
        LocalDate startOn,

        CondolenceReason reason,

        LocalDate occurredOn,

        @Size(max = 200, message = "메모는 200자 이하로 입력해주세요.")
        String note
) {}
