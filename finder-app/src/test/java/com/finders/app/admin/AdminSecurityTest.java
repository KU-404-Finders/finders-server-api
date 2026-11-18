package com.finders.app.admin;

import com.finders.app.auth.config.SecurityConfig;
import com.finders.app.auth.jwt.*;
import com.finders.domain.admin.AdminService;
import com.finders.domain.user.domain.*;
import com.finders.domain.user.repository.UserRepository;
import com.finders.common.dto.admin.AdminDtos.Dashboard;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import jakarta.servlet.Filter;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminSecurityTest {
    @Configuration @EnableWebMvc
    @Import({SecurityConfig.class, JwtAuthenticationFilter.class, AdminController.class})
    static class Config {
        @Bean JwtProvider jwtProvider() { return new JwtProvider("test-only-secret-with-at-least-thirty-two-bytes", 3600, 7200); }
        @Bean UserRepository users() { return mock(UserRepository.class); }
        @Bean AdminService adminService() { return mock(AdminService.class); }
    }
    AnnotationConfigWebApplicationContext context;
    MockMvc mvc;
    JwtProvider jwt;
    UserRepository users;
    AdminService admin;
    @BeforeEach void setup() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext()); context.register(Config.class); context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        jwt = context.getBean(JwtProvider.class); users = context.getBean(UserRepository.class); admin = context.getBean(AdminService.class);
    }
    @AfterEach void close() { context.close(); }
    User account(UserRole role) {
        var user = User.builder().email("test@example.com").name("test").password("hash").role(role).build();
        org.springframework.test.util.ReflectionTestUtils.setField(user, "id", 1L);
        return user;
    }
    @Test void anonymousAndNormalMemberCannotReadOrMutateAdminResources() throws Exception {
        mvc.perform(get("/api/v1/admin/dashboard")).andExpect(status().isForbidden());
        when(users.findByEmail("test@example.com")).thenReturn(Optional.of(account(UserRole.USER)));
        String token = jwt.createAccessToken("test@example.com", 1L);
        mvc.perform(get("/api/v1/admin/dashboard").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/admin/posts/FOUND/1").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        verifyNoInteractions(admin);
    }
    @Test void roleIsRecheckedAgainstDbEvenWithSameOldToken() throws Exception {
        when(users.findByEmail("test@example.com")).thenReturn(Optional.of(account(UserRole.ADMIN)));
        when(admin.dashboard("test@example.com")).thenReturn(new Dashboard(3, 10, 5, 8));
        String token = jwt.createAccessToken("test@example.com", 1L);
        mvc.perform(get("/api/v1/admin/dashboard").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pendingReportCount").value(3));
        clearInvocations(admin);
        when(users.findByEmail("test@example.com")).thenReturn(Optional.of(account(UserRole.USER)));
        mvc.perform(get("/api/v1/admin/dashboard").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        verifyNoInteractions(admin);
    }
    @Test void suspendedOrDeletedAccountsCannotUseExistingAccessTokens() throws Exception {
        var user = account(UserRole.ADMIN); user.setSuspension(true, "test");
        when(users.findByEmail("test@example.com")).thenReturn(Optional.of(user));
        String token = jwt.createAccessToken("test@example.com", 1L);
        mvc.perform(get("/api/v1/admin/dashboard").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.success").value(false));
        when(users.findByEmail("test@example.com")).thenReturn(Optional.empty());
        mvc.perform(get("/api/v1/admin/dashboard").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        verifyNoInteractions(admin);
    }
}
