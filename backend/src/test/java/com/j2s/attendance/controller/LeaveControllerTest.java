package com.j2s.attendance.controller;

import com.j2s.attendance.config.SecurityConfig;
import com.j2s.attendance.dto.LeaveGrantRunDto;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.service.AaService;
import com.j2s.attendance.service.IpWhitelistService;
import com.j2s.attendance.service.LeaveGrantService;
import com.j2s.attendance.service.LeaveKioskAuthService;
import com.j2s.attendance.service.LeaveMemberService;
import com.j2s.attendance.service.LeaveRequestService;
import com.j2s.attendance.service.LeaveService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 휴가관리 API 의 접근 제어와 입력 검증을 확인하는 슬라이스 테스트.
 */
@WebMvcTest(controllers = {LeaveController.class, AdminAuthController.class})
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class LeaveControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private LeaveMemberService memberService;
    @MockBean
    private AaService aaService;
    @MockBean
    private LeaveService leaveService;
    @MockBean
    private LeaveGrantService grantService;
    @MockBean
    private LeaveRequestService requestService;
    @MockBean
    private LeaveKioskAuthService kioskAuthService;
    /** SecurityConfig 가 IpWhitelistFilter 를 거쳐 이 빈을 필요로 한다 */
    @MockBean
    private IpWhitelistService ipWhitelistService;

    private MockHttpSession login() throws Exception {
        return (MockHttpSession) mockMvc.perform(post("/api/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin1234\"}"))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    @Test
    void 로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(get("/api/admin/leaves/members"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 신청_승인과_PIN_발급은_로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(post("/api/admin/leaves/requests/1/approve")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/leaves/members/1/pin")).andExpect(status().isUnauthorized());
    }

    @Test
    void 반려_사유가_없으면_400이다() throws Exception {
        mockMvc.perform(post("/api/admin/leaves/requests/1/reject").session(login())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("반려 사유를 입력해주세요."));
    }

    @Test
    void 명부는_기기관리의_작업자를_사번과_함께_내려준다() throws Exception {
        when(memberService.getAll()).thenReturn(List.of(Worker.builder()
                .id(1L).name("홍길동").employeeNo("S06098")
                .joinedOn(LocalDate.parse("2027-03-10")).build()));

        mockMvc.perform(get("/api/admin/leaves/members").session(login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("홍길동"))
                .andExpect(jsonPath("$[0].employeeNo").value("S06098"))
                .andExpect(jsonPath("$[0].joinedOn").value("2027-03-10"));
    }

    @Test
    void 입사일이_없으면_프로필_설정을_거부하고_한국어_메시지를_준다() throws Exception {
        mockMvc.perform(put("/api/admin/leaves/members/1/profile").session(login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resignedOn\":\"2027-12-31\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("입사일을 입력해주세요."));
    }

    @Test
    void 부여_처리는_asOf_를_생략하면_오늘로_실행한다() throws Exception {
        when(grantService.run(any())).thenReturn(new LeaveGrantRunDto(LocalDate.now(), 2, 1, 0, 0));

        mockMvc.perform(post("/api/admin/leaves/grants/run").session(login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyGranted").value(2))
                .andExpect(jsonPath("$.summerGranted").value(1));

        verify(grantService).run(eq(LocalDate.now()));
    }

    @Test
    void 부여_처리는_asOf_를_주면_그_날짜로_실행한다() throws Exception {
        when(grantService.run(LocalDate.parse("2026-01-31")))
                .thenReturn(new LeaveGrantRunDto(LocalDate.parse("2026-01-31"), 8, 3, 0, 0));

        mockMvc.perform(post("/api/admin/leaves/grants/run")
                        .param("asOf", "2026-01-31").session(login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyGranted").value(8));

        verify(grantService).run(eq(LocalDate.parse("2026-01-31")));
    }

    @Test
    void 부여_처리는_미래_날짜를_거부한다() throws Exception {
        mockMvc.perform(post("/api/admin/leaves/grants/run")
                        .param("asOf", LocalDate.now().plusDays(1).toString()).session(login()))
                .andExpect(status().isBadRequest());

        verify(grantService, never()).run(any());
    }
}
