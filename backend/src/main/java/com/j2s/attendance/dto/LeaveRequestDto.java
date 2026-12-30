package com.j2s.attendance.dto;

import com.j2s.attendance.entity.CondolenceReason;
import com.j2s.attendance.entity.LeaveRequest;
import com.j2s.attendance.entity.LeaveRequestStatus;
import com.j2s.attendance.entity.LeaveType;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record LeaveRequestDto(
        Long id,
        Long workerId,
        String workerName,
        String employeeNo,
        LeaveType type,
        LocalDate startOn,
        LocalDate endOn,
        int days,
        CondolenceReason reason,
        LocalDate occurredOn,
        String note,
        LeaveRequestStatus status,
        String rejectReason,
        LocalDateTime createdAt
) {
    public static LeaveRequestDto from(LeaveRequest r) {
        return new LeaveRequestDto(r.getId(), r.getWorker().getId(), r.getWorker().getName(),
                r.getWorker().getEmployeeNo(), r.getType(), r.getStartOn(), r.getEndOn(), r.getDays(), r.getReason(),
                r.getOccurredOn(), r.getNote(), r.getStatus(), r.getRejectReason(), r.getCreatedAt());
    }
}
