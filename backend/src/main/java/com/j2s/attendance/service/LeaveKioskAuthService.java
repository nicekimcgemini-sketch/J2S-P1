package com.j2s.attendance.service;

import com.j2s.attendance.dto.LeaveKioskSessionDto;
import com.j2s.attendance.dto.LeavePinStatusDto;
import com.j2s.attendance.entity.LeaveKioskSession;
import com.j2s.attendance.entity.LeavePin;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.repository.LeaveKioskSessionRepository;
import com.j2s.attendance.repository.LeavePinRepository;
import com.j2s.attendance.repository.WorkerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 현장 PC 휴가 화면의 본인 인증(사번 + PIN).
 *
 * <p>여럿이 쓰는 PC라 쿠키를 쓰지 않는다. 로그인하면 토큰을 돌려주고 화면이 메모리에만 들고 있다가
 * 요청 헤더로 보낸다. 요청이 없으면 {@link #SESSION_IDLE} 뒤에 만료된다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LeaveKioskAuthService {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK_TIME = Duration.ofMinutes(10);
    static final Duration MAX_LOCK_TIME = Duration.ofHours(24);
    static final Duration SESSION_IDLE = Duration.ofMinutes(5);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final WorkerRepository workerRepository;
    private final LeavePinRepository pinRepository;
    private final LeaveKioskSessionRepository sessionRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    // --- 관리자 ---

    /** 임시 PIN 발급(초기화 겸용). 잠금과 기존 로그인도 함께 풀리고 끊긴다. 원문은 이 응답에서만 볼 수 있다. */
    @Transactional
    public String issueTemporaryPin(Long workerId) {
        if (!workerRepository.existsById(workerId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 작업자입니다.");
        }
        String pin;
        do {
            pin = "%06d".formatted(RANDOM.nextInt(1_000_000));
        } while (isTooSimple(pin));

        LeavePin entity = pinRepository.findForUpdate(workerId)
                .orElseGet(() -> LeavePin.builder().workerId(workerId).build());
        entity.setPinHash(passwordEncoder.encode(pin));
        entity.setMustChange(true);
        entity.setFailedAttempts(0);
        entity.setLockedUntil(null);
        entity.setUpdatedAt(LocalDateTime.now(clock));
        pinRepository.save(entity);
        sessionRepository.deleteByWorkerId(workerId);
        return pin;
    }

    @Transactional(readOnly = true)
    public LeavePinStatusDto pinStatus(Long workerId) {
        return pinRepository.findById(workerId)
                .map(pin -> new LeavePinStatusDto(true, pin.isMustChange(), pin.isLockedAt(LocalDateTime.now(clock))))
                .orElse(new LeavePinStatusDto(false, false, false));
    }

    // --- 직원 ---

    /** 실패 횟수가 저장돼야 하므로 거부 응답에도 롤백하지 않는다. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public LeaveKioskSessionDto login(String employeeNo, String rawPin) {
        LocalDateTime now = LocalDateTime.now(clock);
        Worker worker = workerRepository.findByEmployeeNo(employeeNo).orElseThrow(this::invalidCredentials);
        LeavePin pin = pinRepository.findForUpdate(worker.getId()).orElseThrow(this::invalidCredentials);

        if (pin.isLockedAt(now)) {
            throw locked(pin, now);
        }
        if (!passwordEncoder.matches(rawPin, pin.getPinHash())) {
            pin.setFailedAttempts(pin.getFailedAttempts() + 1);
            boolean lock = pin.getFailedAttempts() % MAX_FAILURES == 0;
            if (lock) {
                pin.setLockedUntil(now.plus(lockTime(pin.getFailedAttempts())));
                log.warn("휴가 PIN 연속 {}회 오류로 잠금: workerId={}", pin.getFailedAttempts(), worker.getId());
            }
            pinRepository.save(pin);
            throw lock ? locked(pin, now) : invalidCredentials();
        }
        if (worker.getResignedOn() != null && now.toLocalDate().isAfter(worker.getResignedOn())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "퇴사 처리된 사번입니다. 관리자에게 문의해주세요.");
        }
        pin.setFailedAttempts(0);
        pin.setLockedUntil(null);
        pinRepository.save(pin);

        sessionRepository.deleteByExpiresAtBefore(now);
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessionRepository.save(new LeaveKioskSession(hash(token), worker.getId(), now.plus(SESSION_IDLE)));
        return new LeaveKioskSessionDto(token, worker.getName(), pin.isMustChange(), (int) SESSION_IDLE.toSeconds());
    }

    /** 토큰의 주인을 확인하고 만료 시각을 늦춘다. 임시 PIN 상태면 휴가 기능을 막는다. */
    @Transactional
    public Long requireWorker(String token) {
        Long workerId = touch(token).getWorkerId();
        boolean usable = pinRepository.findById(workerId).map(pin -> !pin.isMustChange()).orElse(false);
        if (!usable) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "새 PIN을 먼저 정해주세요.");
        }
        return workerId;
    }

    /** 임시 PIN 을 본인 PIN 으로 바꾼다. 이미 바꾼 뒤에는 관리자 초기화를 거쳐야 한다. */
    @Transactional
    public void changePin(String token, String newPin) {
        Long workerId = touch(token).getWorkerId();
        LeavePin pin = pinRepository.findForUpdate(workerId).orElseThrow(this::sessionExpired);
        if (!pin.isMustChange()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "PIN을 다시 바꾸려면 관리자에게 초기화를 요청해주세요.");
        }
        if (isTooSimple(newPin)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "같은 숫자 반복이나 연속된 숫자는 쓸 수 없습니다.");
        }
        if (passwordEncoder.matches(newPin, pin.getPinHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "임시 PIN과 다른 번호로 정해주세요.");
        }
        pin.setPinHash(passwordEncoder.encode(newPin));
        pin.setMustChange(false);
        pin.setUpdatedAt(LocalDateTime.now(clock));
        pinRepository.save(pin);
    }

    @Transactional
    public void logout(String token) {
        if (token != null) {
            sessionRepository.findById(hash(token)).ifPresent(sessionRepository::delete);
        }
    }

    private LeaveKioskSession touch(String token) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (token == null || token.isBlank()) {
            throw sessionExpired();
        }
        LeaveKioskSession session = sessionRepository.findById(hash(token))
                .filter(s -> now.isBefore(s.getExpiresAt()))
                .orElseThrow(this::sessionExpired);
        session.setExpiresAt(now.plus(SESSION_IDLE));
        return sessionRepository.save(session);
    }

    /** 111111, 123456, 654321 처럼 숫자 간격이 모두 같은(0·+1·-1) 번호 */
    static boolean isTooSimple(String pin) {
        int step = pin.charAt(1) - pin.charAt(0);
        if (Math.abs(step) > 1) {
            return false;
        }
        for (int i = 2; i < pin.length(); i++) {
            if (pin.charAt(i) - pin.charAt(i - 1) != step) {
                return false;
            }
        }
        return true;
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 사번 존재 여부나 PIN 발급 여부를 구분해 알려주지 않는다 */
    private ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                "사번 또는 PIN이 올바르지 않습니다. PIN이 없거나 잊었다면 관리자에게 발급을 요청해주세요.");
    }

    /**
     * 5회 연속 오류마다 10분 → 20분 → 40분 … 최대 24시간. 접속 IP 를 제한하지 않아 누구나 시도할 수 있으므로
     * 6자리 PIN 을 오래 두고 맞혀 보는 것을 막는다. 로그인에 성공하거나 PIN 을 재발급하면 처음부터 다시 센다.
     */
    static Duration lockTime(int consecutiveFailures) {
        int doublings = Math.min(consecutiveFailures / MAX_FAILURES - 1, 10);
        Duration time = LOCK_TIME.multipliedBy(1L << doublings);
        return time.compareTo(MAX_LOCK_TIME) > 0 ? MAX_LOCK_TIME : time;
    }

    private ResponseStatusException locked(LeavePin pin, LocalDateTime now) {
        long minutes = Duration.between(now, pin.getLockedUntil()).plusSeconds(59).toMinutes();
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "PIN을 여러 번 잘못 입력해 잠겼습니다. %d분 뒤에 다시 시도하거나 관리자에게 초기화를 요청해주세요."
                        .formatted(minutes));
    }

    private ResponseStatusException sessionExpired() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 시간이 지났습니다. 다시 인증해주세요.");
    }
}
