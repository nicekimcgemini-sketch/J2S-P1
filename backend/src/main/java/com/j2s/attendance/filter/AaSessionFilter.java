package com.j2s.attendance.filter;

import com.j2s.attendance.service.AaService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;

/**
 * AA 세션을 요청마다 다시 확인한다. 권한은 로그인할 때 세션에 저장되므로, 이 확인이 없으면
 * 파트장이 AA 를 해제하거나 비밀번호를 초기화해도 이미 로그인한 화면은 계속 쓸 수 있다.
 */
@RequiredArgsConstructor
public class AaSessionFilter extends OncePerRequestFilter {

    public static final String ROLE = "ROLE_AA";
    /** 로그인할 때의 AaAccount.credentialKey 를 넣어 두는 세션 속성 */
    public static final String CREDENTIAL_KEY = "aaCredentialKey";

    private static final Set<String> ALLOWED_BEFORE_CHANGE =
            Set.of("/api/admin/login", "/api/admin/me", "/api/admin/password");

    private static final UrlPathHelper PATHS = new UrlPathHelper();

    private final AaService aaService;

    public static boolean isAa(Authentication authentication) {
        return authentication != null
                && authentication.getAuthorities().stream().anyMatch(a -> ROLE.equals(a.getAuthority()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (isAa(authentication)) {
            HttpSession session = request.getSession(false);
            Object key = session == null ? null : session.getAttribute(CREDENTIAL_KEY);
            Optional<AaService.AaUser> aa = aaService.findActive(authentication.getName())
                    .filter(user -> user.credentialKey().equals(key));
            if (aa.isEmpty()) {
                if (session != null) {
                    session.invalidate();
                }
                SecurityContextHolder.clearContext();   // 이후는 로그인하지 않은 요청으로 처리된다 (관리자 API 는 401)
            } else if (aa.get().mustChangePassword() && !ALLOWED_BEFORE_CHANGE.contains(PATHS.getPathWithinApplication(request))) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.getWriter().write("{\"message\":\"새 비밀번호를 먼저 정해주세요.\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
