package hn.yeff.identity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:access_${random.uuid};MODE=Oracle;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class AccessIntegrationTest {
    @Autowired JdbcTemplate db;
    @Autowired UserService users;
    @Autowired ObjectMapper json;
    @Autowired MockMvc mvc;
    long teacher, student, group;
    String path, account, username;
    String password = UUID.randomUUID().toString();

    @BeforeEach
    void setup() {
        teacher = users.idOf("profesor");
        group = db.queryForObject("SELECT academic_id.NEXTVAL FROM dual", Long.class);
        db.update("INSERT INTO academy_group(id, teacher_id, group_name) VALUES (?, ?, ?)",
                group, teacher, "Accesos " + group);
        username = "cuenta." + group;
        student = users.createStudent(username, "Alumno ficticio", password);
        db.update("INSERT INTO enrollment(group_id, student_id) VALUES (?, ?)", group, student);
        path = "/api/teacher/groups/" + group + "/access";
        account = path + "/" + student;
    }

    @Test
    void controlChecksApprovalCookieAndSessionAfterReplacementAndRevocation() throws Exception {
        var first = new MockHttpSession();
        login(first, null, null, 200);
        change("ENABLE_CONTROL");
        mvc.perform(get("/api/auth/me").session(first)).andExpect(status().isUnauthorized());

        var browser = new MockHttpSession();
        login(browser, null, null, 428);
        var pending = login(browser, null, "Mi teléfono", 202);
        Cookie key = pending.getResponse().getCookie("YEFF_BROWSER_" + student);
        assertThat(key).isNotNull();
        assertThat(key.isHttpOnly()).isTrue();
        assertThat(key.getSecure()).isTrue();
        assertThat(key.getAttribute("SameSite")).isEqualTo("Strict");
        String hash = db.queryForObject("SELECT token_digest FROM browser_access WHERE student_id = ?", String.class, student);
        assertThat(hash).isEqualTo(BrowserKey.digest(key.getValue())).isNotEqualTo(key.getValue());
        assertThat(pending.getResponse().getContentAsString()).doesNotContain(hash, key.getValue());
        mvc.perform(get("/api/auth/me").session(browser).cookie(key)).andExpect(status().isUnauthorized());
        login(browser, key, "Duplicada", 202);
        var devices = roster().at("/0/devices");
        assertThat(devices.size()).isEqualTo(1);
        assertThat(devices.toString()).doesNotContain(hash, key.getValue());
        assertThat(devices.at("/0/code").asText()).isEqualTo(
                json.readTree(pending.getResponse().getContentAsByteArray()).path("confirmation").asText());
        long old = devices.at("/0/id").asLong();
        decide("APPROVE", old, 204);
        login(browser, key, null, 200);
        // Al pedir recursos estáticos el navegador omite la cookie de /api.
        mvc.perform(get("/yeff.svg").session(browser));
        mvc.perform(get("/v3/api-docs").session(browser)).andExpect(status().isForbidden());
        assertThat(browser.isInvalid()).isFalse();
        mvc.perform(get("/api/auth/me").session(browser).cookie(key)).andExpect(status().isOk());

        var second = new MockHttpSession();
        Cookie other = login(second, null, "Casa", 202).getResponse().getCookie("YEFF_BROWSER_" + student);
        long next = roster().at("/0/devices/0/id").asLong();
        decide("APPROVE", -1, 409);
        assertThat(roster().at("/0/devices").size()).isEqualTo(2);
        decide("APPROVE", next, 204);
        mvc.perform(get("/api/auth/me").session(browser).cookie(key)).andExpect(status().isUnauthorized());
        login(new MockHttpSession(), key, null, 428);
        login(second, other, null, 200);
        mvc.perform(get("/api/auth/me").session(second)).andExpect(status().isUnauthorized());

        var third = new MockHttpSession();
        login(third, other, null, 200);
        decide("REVOKE", next, 204);
        mvc.perform(get("/api/auth/me").session(third).cookie(other)).andExpect(status().isUnauthorized());
        login(new MockHttpSession(), other, null, 428);
        change("DISABLE_CONTROL");
        login(new MockHttpSession(), null, null, 200);
    }

    @Test
    void requestsCanExpireOrBeRejectedWithoutGrantingAccess() throws Exception {
        change("ENABLE_CONTROL");
        Cookie key = login(new MockHttpSession(), null, "Chrome", 202).getResponse().getCookie("YEFF_BROWSER_" + student);
        decide("REJECT", roster().at("/0/devices/0/id").asLong(), 204);
        login(new MockHttpSession(), key, null, 428);
        login(new MockHttpSession(), null, "Otra", 202);
        long id = roster().at("/0/devices/0/id").asLong();
        db.update("UPDATE browser_access SET expires_at = CURRENT_TIMESTAMP WHERE id = ?", id);
        decide("APPROVE", id, 409);
        assertThat(roster().at("/0/devices").size()).isZero();
        for (int i = 0; i < 3; i++) login(new MockHttpSession(), null, "Teléfono", 202);
        login(new MockHttpSession(), null, "Cuarta", 429);
    }

    @Test
    void teacherCanSuspendResetAndCloseSessionsWithoutLosingHistory() throws Exception {
        var session = new MockHttpSession();
        login(session, null, null, 200);
        change("CLOSE_SESSIONS");
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
        session = new MockHttpSession();
        login(session, null, null, 200);
        change("SUSPEND");
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
        login(new MockHttpSession(), null, null, 401);
        assertThat(roster().at("/0/enabled").asBoolean()).isFalse();
        change("REACTIVATE");
        String newPassword = UUID.randomUUID().toString();
        update("profesor", account, Map.of("action", "RESET_PASSWORD", "newPassword", "corta"), 400);
        update("profesor", account, Map.of("action", "RESET_PASSWORD", "newPassword", newPassword), 204);
        login(new MockHttpSession(), null, null, 401);
        String old = password;
        password = newPassword;
        login(new MockHttpSession(), null, null, 200);
        var response = mvc.perform(get(account + "/events").with(user("profesor").roles("TEACHER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].operation").value("LOGIN")).andReturn();
        assertThat(response.getResponse().getContentAsString())
                .contains("RESET_PASSWORD", "LOGIN_FAILED", "SUSPEND", "CLOSE_SESSIONS", "REACTIVATE")
                .doesNotContain(old, password, "token_digest");
    }

    @Test
    void neitherAnotherTeacherNorAStudentCanReadOrChangeTheAccount() throws Exception {
        String other = "docente." + group;
        db.update("""
                INSERT INTO app_user(username, display_name, role, password_hash)
                SELECT ?, 'Otra docente', 'TEACHER', password_hash FROM app_user WHERE id = ?
                """, other, teacher);
        mvc.perform(get(path).with(user(other).roles("TEACHER"))).andExpect(status().isNotFound());
        mvc.perform(get(account + "/events").with(user(other).roles("TEACHER"))).andExpect(status().isNotFound());
        update(other, account, Map.of("action", "SUSPEND"), 404);
        update("profesor", path + "/" + teacher, Map.of("action", "SUSPEND"), 404);
        mvc.perform(get(path).with(user(username).roles("STUDENT"))).andExpect(status().isForbidden());
        mvc.perform(post(account).with(user(username).roles("STUDENT")).with(csrf())
            .contentType(APPLICATION_JSON).content("{\"action\":\"CLOSE_SESSIONS\"}")).andExpect(status().isForbidden());
        mvc.perform(post(account).with(user("profesor").roles("TEACHER"))
            .contentType(APPLICATION_JSON).content("{\"action\":\"CLOSE_SESSIONS\"}")).andExpect(status().isForbidden());
        assertThat(roster().at("/0/enabled").asBoolean()).isTrue();
    }

    private MvcResult login(MockHttpSession session, Cookie cookie, String label, int expected) throws Exception {
        var body = new HashMap<>(Map.of("username", username, "password", password));
        if (label != null) body.put("deviceName", label);
        var request = post("/api/auth/login").secure(true).session(session).with(csrf())
            .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(body));
        if (cookie != null) request.cookie(cookie);
        return mvc.perform(request).andExpect(status().is(expected)).andReturn();
    }

    private JsonNode roster() throws Exception {
        return json.readTree(mvc.perform(get(path).with(user("profesor").roles("TEACHER")))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
    }

    private void change(String action) throws Exception {
        update("profesor", account, Map.of("action", action), 204);
    }

    private void decide(String action, long device, int expected) throws Exception {
        update("profesor", account, Map.of("action", action, "deviceId", device), expected);
    }

    private void update(String teacher, String path, Object body, int expected) throws Exception {
        mvc.perform(post(path).with(user(teacher).roles("TEACHER")).with(csrf()).contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(body))).andExpect(status().is(expected));
    }
}
