package com.j2s.attendance.dto;

import java.util.Set;

/**
 * 로그인된 관리자 세션 정보.
 * sessionTimeoutSeconds 는 마지막 관리자 API 요청 이후 세션이 유지되는 시간(초) — 프론트 자동 로그아웃 카운트다운에 쓴다.
 * approvableWorkerIds 는 휴가를 승인·등록할 수 있는 직원이고, 파트장은 전원이라 null 이다.
 */
public record AdminSessionDto(String username, String displayName, Role role, boolean mustChangePassword,
                              Set<Long> approvableWorkerIds, int sessionTimeoutSeconds) {

    public enum Role { PART_LEADER, AA }
}
