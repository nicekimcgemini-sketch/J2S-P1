package com.j2s.attendance.controller;

import com.j2s.attendance.dto.AdminLoginRequestDto;
import com.j2s.attendance.dto.AdminPasswordChangeDto;
import com.j2s.attendance.dto.AdminSessionDto;
import com.j2s.attendance.filter.AaSessionFilter;
import com.j2s.attendance.service.AaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.List;

/**
 * 관리자 로그인/세션 확인 API. 로그아웃(POST /api/admin/logout)은 SecurityConfig 의 LogoutFilter 가 처리한다.
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminAuthController {

    private static final String PART_LEADER = "admin";

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final AaService aaService;

    @Value("${server.servlet.session.timeout}")
    private Duration sessionTimeout;

    @PostMapping("/login")
    public ResponseEntity<AdminSessionDto> login(@Valid @RequestBody AdminLoginRequestDto dto,
                                                 HttpServletRequest request,
                                                 HttpServletResponse response) {
        AaService.AaUser aa = null;
        Authentication authentication;
        if (PART_LEADER.equals(dto.getUsername().trim())) {
            authentication = authenticatePartLeader(dto.getPassword());
        } else {
            aa = aaService.login(dto.getUsername(), dto.getPassword());
            authentication = UsernamePasswordAuthenticationToken.authenticated(
                    aa.employeeNo(), null, List.of(new SimpleGrantedAuthority(AaSessionFilter.ROLE)));
        }

        // 세션 고정 공격 방지: 로그인 전부터 있던 세션이면 ID 를 새로 발급한다
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        HttpSession session = request.getSession(true);
        session.setMaxInactiveInterval((int) sessionTimeout.toSeconds());
        if (aa != null) {
            session.setAttribute(AaSessionFilter.CREDENTIAL_KEY, aa.credentialKey());
        }

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        return ResponseEntity.ok(toDto(authentication, session));
    }

    // 현재 세션이 살아 있는지 확인 (만료됐으면 SecurityConfig 에서 401)
    @GetMapping("/me")
    public ResponseEntity<AdminSessionDto> me(Authentication authentication, HttpServletRequest request) {
        return ResponseEntity.ok(toDto(authentication, request.getSession()));
    }

    /** AA 본인의 비밀번호 변경. 다른 곳에 로그인된 세션은 끊기고 이 세션은 유지된다. */
    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody AdminPasswordChangeDto dto,
                                               Authentication authentication, HttpServletRequest request) {
        if (!AaSessionFilter.isAa(authentication)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "파트장 비밀번호는 서버 설정에서 바꿉니다.");
        }
        AaService.AaUser aa = aaService.changePassword(authentication.getName(), dto.currentPassword(), dto.newPassword());
        request.getSession().setAttribute(AaSessionFilter.CREDENTIAL_KEY, aa.credentialKey());
        return ResponseEntity.noContent().build();
    }

    private Authentication authenticatePartLeader(String password) {
        try {
            return authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(PART_LEADER, password));
        } catch (AuthenticationException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 올바르지 않습니다.");
        }
    }

    private AdminSessionDto toDto(Authentication authentication, HttpSession session) {
        int timeout = session.getMaxInactiveInterval();
        if (!AaSessionFilter.isAa(authentication)) {
            return new AdminSessionDto(authentication.getName(), "파트장", AdminSessionDto.Role.PART_LEADER, false, null, timeout);
        }
        AaService.AaUser aa = aaService.findActive(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "AA 권한이 해제되었습니다."));
        return new AdminSessionDto(aa.employeeNo(), aa.name(), AdminSessionDto.Role.AA, aa.mustChangePassword(),
                aaService.approvableWorkerIds(aa.workerId()), timeout);
    }
}
