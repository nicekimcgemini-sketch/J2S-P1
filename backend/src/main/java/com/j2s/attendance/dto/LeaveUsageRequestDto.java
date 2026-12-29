package com.j2s.attendance.dto;

import com.j2s.attendance.entity.LeaveType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** 월차·여름휴가 사용 등록. 경조휴가는 CondolenceLeaveRequestDto 를 쓴다. */
public record LeaveUsageRequestDto(
        @NotNull(message = "휴가 종류를 선택해주세요.")
        LeaveType type,

        @NotNull(message = "사용일을 입력해주세요.")
        LocalDate usedOn,

        @Size(max = 200, message = "메모는 200자 이하로 입력해주세요.")
        String note
) {}
