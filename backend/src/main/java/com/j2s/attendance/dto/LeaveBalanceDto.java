package com.j2s.attendance.dto;

import java.time.LocalDate;

/**
 * 한 사람의 연도별 휴가 현황. 대상은 기기관리와 같은 작업자 명부다. 금액·정산은 다루지 않고 일수만 센다.
 * 월차와 여름휴가는 잔여를 따로 관리하므로 각각의 묶음으로 내려준다.
 */
public record LeaveBalanceDto(
        Long workerId,
        String name,
        String employeeNo,
        LocalDate joinedOn,
        LocalDate resignedOn,
        int year,
        Balance monthly,
        Balance summer,
        /** 경조휴가는 부여 없이 사용만 집계한다 (월차·여름휴가에서 차감하지 않음) */
        int condolenceUsed
) {
    public record Balance(int granted, int used, int expired, int remaining) {}
}
