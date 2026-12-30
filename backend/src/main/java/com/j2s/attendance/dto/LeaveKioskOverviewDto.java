package com.j2s.attendance.dto;

import java.util.List;

/**
 * 현장 PC 휴가 화면에 보여줄 본인 현황.
 *
 * @param requests 승인 대기·반려된 신청 (승인된 것은 usages 로 보인다)
 * @param usages   올해 이후 확정된 휴가
 */
public record LeaveKioskOverviewDto(
        LeaveBalanceDto balance,
        List<LeaveRequestDto> requests,
        List<LeaveHistoryDto.UsageItem> usages
) {}
