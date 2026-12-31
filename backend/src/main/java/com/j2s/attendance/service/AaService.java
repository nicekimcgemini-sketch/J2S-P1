package com.j2s.attendance.service;

import com.j2s.attendance.dto.AaDto;
import com.j2s.attendance.entity.AaAccount;
import com.j2s.attendance.entity.LeaveApprover;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.repository.AaAccountRepository;
import com.j2s.attendance.repository.LeaveApproverRepository;
import com.j2s.attendance.repository.WorkerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * AA(관리자 화면을 쓰는 직원)의 지정·로그인과 휴가 승인 담당.
 *
 * <p>파트장은 {@code admin} 계정 하나이고 모든 권한을 가진다. AA 는 사번으로 로그인해 권한 관리를 뺀 기능을 쓰되,
 * 휴가를 확정하거나 취소하는 일은 파트장이 맡긴 AP 에게만 할 수 있다. AA 자신의 휴가는 파트장만 승인한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AaService {

    static final int MIN_PASSWORD_LENGTH = 10;
    /** BCrypt 는 72바이트까지만 비교한다 */
    static final int MAX_PASSWORD_BYTES = 72;

    /** 눈으로 옮겨 적을 때 헷갈리는 글자(0·O, 1·l·I)는 뺀다 */
    private static final String TEMP_PASSWORD_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AaAccountRepository accountRepository;
    private final LeaveApproverRepository approverRepository;
    private final WorkerRepository workerRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    /** 로그인된 AA */
    public record AaUser(Long workerId, String employeeNo, String name, boolean mustChangePassword, String credentialKey) {
    }

    // --- 파트장: 권한 관리 ---

    @Transactional(readOnly = true)
    public List<AaDto> getAll() {
        LocalDateTime now = LocalDateTime.now(clock);
        Map<Long, List<Long>> approvals = approverRepository.findAll().stream().collect(Collectors.groupingBy(
                LeaveApprover::getAaWorkerId, Collectors.mapping(LeaveApprover::getApWorkerId, Collectors.toList())));
        List<AaAccount> accounts = accountRepository.findAll();
        Map<Long, Worker> workers = workerRepository.findAllById(accounts.stream().map(AaAccount::getWorkerId).toList())
                .stream().collect(Collectors.toMap(Worker::getId, Function.identity()));
        return accounts.stream()
                .filter(a -> workers.containsKey(a.getWorkerId()))
                .map(a -> {
                    Worker w = workers.get(a.getWorkerId());
                    return new AaDto(w.getId(), w.getName(), w.getEmployeeNo(), a.isMustChange(), a.isLockedAt(now),
                            approvals.getOrDefault(w.getId(), List.of()));
                })
                .sorted(Comparator.comparing(AaDto::name).thenComparing(AaDto::employeeNo))
                .toList();
    }

    /** AA 로 지정하고 임시 비밀번호를 돌려준다. 원문은 이 응답에서만 볼 수 있다. */
    @Transactional
    public String designate(Long workerId) {
        Worker worker = workerRepository.findById(workerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 직원입니다."));
        if (isResigned(worker)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "퇴사한 직원은 AA로 지정할 수 없습니다.");
        }
        if (accountRepository.existsById(workerId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 AA로 지정된 직원입니다.");
        }
        approverRepository.deleteByAp(workerId);   // AA 의 휴가는 파트장만 승인한다
        return issueTemporaryPassword(AaAccount.builder().workerId(workerId).build());
    }

    /** 임시 비밀번호 재발급. 잠금이 풀리고 기존 로그인은 끊긴다. */
    @Transactional
    public String resetPassword(Long workerId) {
        return issueTemporaryPassword(accountRepository.findForUpdate(workerId).orElseThrow(this::notAa));
    }

    /** AA 해제. 로그인돼 있어도 다음 요청부터 막히고, 맡았던 승인 담당도 사라진다. */
    @Transactional
    public void revoke(Long workerId) {
        AaAccount account = accountRepository.findForUpdate(workerId).orElseThrow(this::notAa);
        approverRepository.deleteByAa(workerId);
        accountRepository.deleteById(account.getWorkerId());
    }

    /** 이 AA 가 휴가 승인을 맡을 AP 목록을 통째로 바꾼다 */
    @Transactional
    public void setApprovals(Long aaWorkerId, Set<Long> apWorkerIds) {
        accountRepository.findForUpdate(aaWorkerId).orElseThrow(this::notAa);
        if (workerRepository.findAllById(apWorkerIds).size() != apWorkerIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "존재하지 않는 직원이 포함돼 있습니다.");
        }
        if (!accountRepository.findAllById(apWorkerIds).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "AA의 휴가는 파트장만 승인할 수 있습니다.");
        }
        approverRepository.deleteByAa(aaWorkerId);
        approverRepository.saveAll(apWorkerIds.stream()
                .map(ap -> LeaveApprover.builder().aaWorkerId(aaWorkerId).apWorkerId(ap).build())
                .toList());
    }

    // --- AA: 로그인 ---

    /** 실패 횟수가 저장돼야 하므로 거부 응답에도 롤백하지 않는다. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AaUser login(String username, String rawPassword) {
        LocalDateTime now = LocalDateTime.now(clock);
        Worker worker = workerRepository.findByEmployeeNo(username.trim().toUpperCase(Locale.ROOT))
                .orElseThrow(this::invalidCredentials);
        AaAccount account = accountRepository.findForUpdate(worker.getId()).orElseThrow(this::invalidCredentials);

        if (account.isLockedAt(now)) {
            throw locked(account, now);
        }
        if (!matches(rawPassword, account)) {
            account.setFailedAttempts(account.getFailedAttempts() + 1);
            boolean lock = account.getFailedAttempts() % LeaveKioskAuthService.MAX_FAILURES == 0;
            if (lock) {
                account.setLockedUntil(now.plus(LeaveKioskAuthService.lockTime(account.getFailedAttempts())));
                log.warn("AA 비밀번호 연속 {}회 오류로 잠금: workerId={}", account.getFailedAttempts(), worker.getId());
            }
            accountRepository.save(account);
            throw lock ? locked(account, now) : invalidCredentials();
        }
        if (isResigned(worker)) {
            throw invalidCredentials();
        }
        account.setFailedAttempts(0);
        account.setLockedUntil(null);
        accountRepository.save(account);
        return toUser(worker, account);
    }

    /** 지금도 AA 인지. 해제·퇴사했으면 비어 있다 — 로그인된 세션도 요청마다 이 값으로 다시 확인한다. */
    @Transactional(readOnly = true)
    public Optional<AaUser> findActive(String employeeNo) {
        return workerRepository.findByEmployeeNo(employeeNo)
                .filter(worker -> !isResigned(worker))
                .flatMap(worker -> accountRepository.findById(worker.getId()).map(account -> toUser(worker, account)));
    }

    @Transactional
    public AaUser changePassword(String employeeNo, String currentPassword, String newPassword) {
        Worker worker = workerRepository.findByEmployeeNo(employeeNo).orElseThrow(this::notAa);
        AaAccount account = accountRepository.findForUpdate(worker.getId()).orElseThrow(this::notAa);
        if (!matches(currentPassword, account)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "현재 비밀번호가 올바르지 않습니다.");
        }
        requireStrong(newPassword, employeeNo);
        if (newPassword.equals(currentPassword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "지금과 다른 비밀번호로 정해주세요.");
        }
        setPassword(account, newPassword, false);
        return toUser(worker, account);
    }

    // --- 휴가 승인 권한 ---

    /** @param approverEmployeeNo AA 의 사번. 파트장이면 null */
    @Transactional(readOnly = true)
    public void requireCanApprove(String approverEmployeeNo, Long workerId) {
        if (approverEmployeeNo == null) {
            return;
        }
        boolean allowed = findActive(approverEmployeeNo)
                .map(aa -> approverRepository.existsByAaWorkerIdAndApWorkerId(aa.workerId(), workerId))
                .orElse(false);
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "이 직원의 휴가 승인 권한이 없습니다. 파트장에게 요청해주세요.");
        }
    }

    @Transactional(readOnly = true)
    public Set<Long> approvableWorkerIds(Long aaWorkerId) {
        return approverRepository.findByAaWorkerId(aaWorkerId).stream()
                .map(LeaveApprover::getApWorkerId)
                .collect(Collectors.toSet());
    }

    // --- 내부 ---

    private String issueTemporaryPassword(AaAccount account) {
        String password = RANDOM.ints(12, 0, TEMP_PASSWORD_CHARS.length())
                .mapToObj(i -> String.valueOf(TEMP_PASSWORD_CHARS.charAt(i)))
                .collect(Collectors.joining());
        setPassword(account, password, true);
        return password;
    }

    private void setPassword(AaAccount account, String password, boolean mustChange) {
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setMustChange(mustChange);
        account.setCredentialKey(UUID.randomUUID().toString());
        account.setFailedAttempts(0);
        account.setLockedUntil(null);
        account.setUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);
    }

    private boolean matches(String raw, AaAccount account) {
        return raw.getBytes(StandardCharsets.UTF_8).length <= MAX_PASSWORD_BYTES
                && passwordEncoder.matches(raw, account.getPasswordHash());
    }

    private static void requireStrong(String password, String employeeNo) {
        if (password.length() < MIN_PASSWORD_LENGTH || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES
                || password.chars().noneMatch(Character::isLetter) || password.chars().noneMatch(Character::isDigit)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "비밀번호는 글자와 숫자를 섞어 10자 이상으로 정해주세요.");
        }
        if (password.toUpperCase(Locale.ROOT).contains(employeeNo)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "비밀번호에 사번을 넣을 수 없습니다.");
        }
    }

    private boolean isResigned(Worker worker) {
        return worker.getResignedOn() != null && LocalDate.now(clock).isAfter(worker.getResignedOn());
    }

    private static AaUser toUser(Worker worker, AaAccount account) {
        return new AaUser(worker.getId(), worker.getEmployeeNo(), worker.getName(), account.isMustChange(),
                account.getCredentialKey());
    }

    private ResponseStatusException notAa() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "AA로 지정된 직원이 아닙니다.");
    }

    /** 사번이 있는지, AA 인지를 구분해 알려주지 않는다 */
    private ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 올바르지 않습니다.");
    }

    private ResponseStatusException locked(AaAccount account, LocalDateTime now) {
        long minutes = Duration.between(now, account.getLockedUntil()).plusSeconds(59).toMinutes();
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "비밀번호를 여러 번 잘못 입력해 잠겼습니다. %d분 뒤에 다시 시도하거나 파트장에게 초기화를 요청해주세요.".formatted(minutes));
    }
}
