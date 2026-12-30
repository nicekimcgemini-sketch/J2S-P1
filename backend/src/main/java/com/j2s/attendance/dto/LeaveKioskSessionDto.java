package com.j2s.attendance.dto;

/** @param mustChangePin 임시 PIN 이라 새 PIN 을 먼저 정해야 한다 */
public record LeaveKioskSessionDto(String token, String workerName, boolean mustChangePin, int expiresInSeconds) {}
