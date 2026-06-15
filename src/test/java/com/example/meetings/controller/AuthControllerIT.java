package com.example.meetings.controller;

import com.example.meetings.config.SecurityConfig;
import com.example.meetings.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * REST-level integration test for authentication endpoints. Uses a MockMvc web slice with the
 * real {@link SecurityConfig} imported, so the public/authenticated rules are genuinely applied.
 * The service layer is mocked.
 */
@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerIT {

    @Autowired private MockMvc mvc;
    @MockBean private UserService userService;

    @Test
    void loginPageIsPublic() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("login"));
    }

    @Test
    void registerPageIsPublic() throws Exception {
        mvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(view().name("register"));
    }

    @Test
    void registeringRedirectsToLogin() throws Exception {
        mvc.perform(post("/register")
                        .param("username", "alice")
                        .param("email", "alice@example.pt")
                        .param("password", "secret")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered"));

        verify(userService).register("alice", "alice@example.pt", "secret");
    }

    @Test
    void aDuplicateUsernameReRendersTheFormWithAnError() throws Exception {
        doThrow(new IllegalArgumentException("Username already taken"))
                .when(userService).register(anyString(), anyString(), anyString());

        mvc.perform(post("/register")
                        .param("username", "alice")
                        .param("email", "alice@example.pt")
                        .param("password", "secret")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("register"))
                .andExpect(model().attributeExists("error"));
    }

    @Test
    void postingRegisterWithoutCsrfIsForbidden() throws Exception {
        mvc.perform(post("/register")
                        .param("username", "alice")
                        .param("email", "alice@example.pt")
                        .param("password", "secret"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rootRedirectsToCalendar() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/calendar"));
    }
}
