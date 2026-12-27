package hn.yeff.identity;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class IdentityIntegrationTest {
    private static final String TEACHER_PASSWORD = UUID.randomUUID().toString();

    @DynamicPropertySource
    static void credentials(DynamicPropertyRegistry properties) {
        properties.add("yeff.bootstrap-password", () -> TEACHER_PASSWORD);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserService users;
    @Autowired JdbcTemplate db;

    @Test
    void teacherLoginRotatesSessionAndDoesNotResetOnRestart() throws Exception {
        users.initializeTeacher(UUID.randomUUID().toString());
        MockHttpSession session = new MockHttpSession();
        String oldId = session.getId();
        var credentials = Map.of("username", "PROFESOR", "password", TEACHER_PASSWORD);
        var login = withToken("/api/auth/login", session, credentials);
        mvc.perform(login).andExpect(status().isOk())
            .andExpect(jsonPath("$.username").value("profesor"))
            .andExpect(jsonPath("$.role").value("TEACHER"))
            .andExpect(jsonPath("$.password").doesNotExist())
            .andExpect(header().string("Cache-Control", containsString("no-store")));
        assertThat(session.getId()).isNotEqualTo(oldId);
        SecurityContext saved = (SecurityContext) session.getAttribute(
            HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(saved.getAuthentication().getCredentials()).isNull();
        var principal = (UserService.Account) saved.getAuthentication().getPrincipal();
        assertThat(principal.getPassword()).isNull();
        mvc.perform(login).andExpect(status().isForbidden()); // token anterior
        mvc.perform(get("/api/teacher/groups").session(session)).andExpect(status().isOk());
        mvc.perform(get("/api/student/lessons").session(session)).andExpect(status().isForbidden());
        mvc.perform(withToken("/api/auth/logout", session, Map.of())).andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void noAnonymousAccessNoPublicSignupAndNoLoginWithoutCsrf() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/teacher/groups")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/student/lessons")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isForbidden());
        mvc.perform(withToken("/api/auth/register", new MockHttpSession(), Map.of()))
            .andExpect(status().isUnauthorized());
        attempt("profesor", "incorrecta", new MockHttpSession()).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Usuario o contraseña incorrectos."));
        attempt("ausente", "incorrecta", new MockHttpSession()).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Usuario o contraseña incorrectos."));
    }

    @Test
    void studentCannotEnterTeacherAreaOrKeepOldSessionsAfterPasswordChange() throws Exception {
        String password = UUID.randomUUID().toString();
        String replacement = UUID.randomUUID().toString();
        users.createStudent("Prueba1", "Alumno ficticio", password);
        MockHttpSession first = new MockHttpSession();
        MockHttpSession second = new MockHttpSession();
        attempt("prueba1", password, first).andExpect(status().isOk());
        attempt("PRUEBA1", password, second).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").session(first))
            .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Alumno ficticio"))
            .andExpect(jsonPath("$.role").value("STUDENT"));
        mvc.perform(get("/api/student/lessons").session(first)).andExpect(status().isOk());
        mvc.perform(get("/api/teacher/groups").session(first)).andExpect(status().isForbidden());
        mvc.perform(withToken("/api/teacher/groups", first, Map.of("name", "No permitido")))
            .andExpect(status().isForbidden());
        mvc.perform(withToken("/api/auth/password", first,
            Map.of("currentPassword", "incorrecta", "newPassword", replacement)))
            .andExpect(status().isBadRequest());
        mvc.perform(withToken("/api/auth/password", first,
            Map.of("currentPassword", password, "newPassword", replacement)))
            .andExpect(status().isNoContent());
        assertThat(first.isInvalid()).isTrue();
        mvc.perform(get("/api/auth/me").session(second)).andExpect(status().isUnauthorized());
        attempt("prueba1", password, new MockHttpSession()).andExpect(status().isUnauthorized());
        attempt("prueba1", replacement, new MockHttpSession()).andExpect(status().isOk());
    }

    @Test
    void userNamesAreUniqueAndHashesAreSalted() {
        String password = UUID.randomUUID().toString();
        long one = users.createStudent("Prueba2", "Segundo", password);
        long two = users.createStudent("Prueba3", "Tercero", password);
        String first = db.queryForObject("SELECT password_hash FROM app_user WHERE id = ?", String.class, one);
        String second = db.queryForObject("SELECT password_hash FROM app_user WHERE id = ?", String.class, two);
        assertThat(first).isNotEqualTo(password).isNotEqualTo(second);
        assertThatThrownBy(() -> users.createStudent("PRUEBA2", "Duplicado", password))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        assertThatThrownBy(() -> users.createStudent("abc", "Prueba", "corta"))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
    }

    private ResultActions attempt(String username, String password, MockHttpSession session) throws Exception {
        return mvc.perform(withToken("/api/auth/login", session, Map.of("username", username, "password", password)));
    }

    private MockHttpServletRequestBuilder withToken(String path, MockHttpSession session, Object body) throws Exception {
        var result = mvc.perform(get("/api/auth/csrf").session(session)).andExpect(status().isOk()).andReturn();
        var csrf = json.readTree(result.getResponse().getContentAsByteArray());
        return post(path).session(session).header(csrf.get("headerName").asText(), csrf.get("token").asText())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
    }
}
