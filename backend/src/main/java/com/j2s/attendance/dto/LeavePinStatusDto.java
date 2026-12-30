package com.j2s.attendance.dto;

/** 관리자 화면의 PIN 상태. PIN 자체는 발급 직후 한 번만 내려준다. */
public record LeavePinStatusDto(boolean issued, boolean mustChange, boolean locked) {}
