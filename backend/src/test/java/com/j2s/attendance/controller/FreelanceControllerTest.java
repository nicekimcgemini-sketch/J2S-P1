package com.j2s.attendance.controller;

import com.j2s.attendance.config.SecurityConfig;
import com.j2s.attendance.dto.LeaveGrantRunDto;
import com.j2s.attendance.entity.Freelancer;
import com.j2s.attendance.service.FreelanceLeaveService;
import com.j2s.attendance.service.FreelancerService;
import com.j2s.attendance.service.IpWhitelistService;
import com.j2s.attendance.service.LeaveGrantService;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 프리랜서 휴가 API 의 접근 제어와 입력 검증을 확인하는 슬라이스 테스트.
 */
@WebMvcTest(controllers = {FreelanceController.class, AdminAuthController.class})
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class FreelanceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private FreelancerService freelancerService;
    @MockBean
    private FreelanceLeaveService leaveService;
    @MockBean
    private LeaveGrantService grantService;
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
        mockMvc.perform(get("/api/admin/freelancers"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 로그인하면_인원_목록을_조회할_수_있다() throws Exception {
        when(freelancerService.getAll()).thenReturn(List.of(Freelancer.builder()
                .id(1L).name("홍길동").joinedOn(LocalDate.parse("2027-03-10")).build()));

        mockMvc.perform(get("/api/admin/freelancers").session(login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("홍길동"))
                .andExpect(jsonPath("$[0].joinedOn").value("2027-03-10"));
    }

    @Test
    void 이름이_비면_등록을_거부하고_한국어_메시지를_준다() throws Exception {
        mockMvc.perform(post("/api/admin/freelancers").session(login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \",\"joinedOn\":\"2027-03-10\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("이름을 입력해주세요."));
    }

    @Test
    void 입사일이_없으면_등록을_거부한다() throws Exception {
        mockMvc.perform(post("/api/admin/freelancers").session(login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"홍길동\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("입사일을 입력해주세요."));
    }

    @Test
    void 부여_처리는_asOf_를_생략하면_오늘로_실행한다() throws Exception {
        when(grantService.run(any())).thenReturn(new LeaveGrantRunDto(LocalDate.now(), 2, 1, 0, 0));

        mockMvc.perform(post("/api/admin/freelancers/leave-grants/run").session(login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyGranted").value(2))
                .andExpect(jsonPath("$.summerGranted").value(1));

        verify(grantService).run(eq(LocalDate.now()));
    }

    @Test
    void 부여_처리는_asOf_를_주면_그_날짜로_실행한다() throws Exception {
        when(grantService.run(LocalDate.parse("2027-12-31")))
                .thenReturn(new LeaveGrantRunDto(LocalDate.parse("2027-12-31"), 8, 3, 0, 0));

        mockMvc.perform(post("/api/admin/freelancers/leave-grants/run")
                        .param("asOf", "2027-12-31").session(login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyGranted").value(8));

        verify(grantService).run(eq(LocalDate.parse("2027-12-31")));
    }
}
