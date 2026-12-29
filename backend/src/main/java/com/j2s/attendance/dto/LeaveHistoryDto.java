package com.j2s.attendance.dto;

import com.j2s.attendance.entity.CondolenceReason;
import com.j2s.attendance.entity.ExpiryReason;
import com.j2s.attendance.entity.GrantStatus;
import com.j2s.attendance.entity.LeaveType;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 부여·소멸 이력과 사용 내역 */
public record LeaveHistoryDto(
        List<GrantItem> grants,
        List<UsageItem> usages
) {
    public record GrantItem(
            Long id,
            LeaveType type,
            LocalDate grantedOn,
            LocalDate expiresOn,
            /** 월차의 만근 대상 월(그 달 1일). 여름휴가는 null */
            LocalDate targetMonth,
            GrantStatus status,
            ExpiryReason expiryReason,
            LocalDateTime expiredAt
    ) {}

    public record UsageItem(
            Long id,
            LeaveType type,
            LocalDate usedOn,
            String note,
            CondolenceReason condolenceReason,
            LocalDate condolenceOccurredOn
    ) {}
}
