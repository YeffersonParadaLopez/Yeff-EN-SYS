package hn.yeff.identity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true"})
@AutoConfigureMockMvc
class DocumentationAccessTest {
    private static final String PASSWORD = UUID.randomUUID().toString();

    @DynamicPropertySource
    static void credentials(DynamicPropertyRegistry properties) {
        properties.add("yeff.bootstrap-password", () -> PASSWORD);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private MockHttpSession teacher(String password) throws Exception {
        var session = new MockHttpSession();
        mvc.perform(post("/api/auth/login").session(session).with(csrf()).contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("username", "profesor", "password", password))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("TEACHER"));
        return session;
    }

    @Test
    void passwordChangeRevokesDocumentationAccessBeforeAnyFurtherApiCall() throws Exception {
        // Cada ruta se comprueba desde una sesión independiente que aún no visitó la API tras el cambio.
        var others = new LinkedHashMap<String, MockHttpSession>();
        for (String path : List.of("/v3/api-docs", "/v3/api-docs.yaml", "/v3/api-docs/swagger-config",
                "/swagger-ui.html", "/swagger-ui/index.html", "/webjars/swagger-ui/swagger-ui.css")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            others.put(path, teacher(PASSWORD));
        }
        var first = teacher(PASSWORD);
        mvc.perform(get("/v3/api-docs").session(first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").isString())
                .andExpect(jsonPath("$.paths['/api/auth/login'].post").exists());
        mvc.perform(get("/swagger-ui/index.html").session(first)).andExpect(status().isOk());
        String next = UUID.randomUUID().toString();
        mvc.perform(post("/api/auth/password").session(first).with(csrf()).contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("currentPassword", PASSWORD, "newPassword", next))))
                .andExpect(status().isNoContent());
        for (var prior : others.entrySet()) {
            mvc.perform(get(prior.getKey()).session(prior.getValue())).andExpect(status().isUnauthorized());
            assertThat(prior.getValue().isInvalid()).isTrue();
        }
        mvc.perform(get("/v3/api-docs").session(teacher(next))).andExpect(status().isOk());
    }
}
