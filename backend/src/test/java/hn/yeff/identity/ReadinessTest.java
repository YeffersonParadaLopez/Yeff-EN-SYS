package hn.yeff.identity;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ApplicationAvailabilityBean;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ReadinessTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ApplicationAvailability availability;

    @Test
    void onlyTheReadinessGetIsPublic() throws Exception {
        expectProbe(mvc, 200, "UP");
        mvc.perform(get("/api/health/details")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/health/ready")).andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    void requiresTheBootstrapTeacherToBeActive() throws Exception {
        db.update("UPDATE app_user SET enabled = 0 WHERE username = ?", UserService.TEACHER_LOGIN);
        expectProbe(mvc, 503, "DOWN");
    }

    @Test
    void refusesTrafficBeforeStartupCompletesEvenWhenTheDatabaseIsReady() throws Exception {
        var starting = new ReadinessController(new ApplicationAvailabilityBean(), db);
        expectProbe(MockMvcBuilders.standaloneSetup(starting).build(), 503, "DOWN");
    }

    @Test
    void missingSchemaReturnsNoDatabaseDetails() throws Exception {
        var empty = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:"));
        var probe = new ReadinessController(availability, empty);
        expectProbe(MockMvcBuilders.standaloneSetup(probe).build(), 503, "DOWN");
    }

    private static void expectProbe(MockMvc client, int code, String state) throws Exception {
        var result = client.perform(get("/api/health/ready"))
                .andExpect(status().is(code))
                .andExpect(content().contentTypeCompatibleWith(APPLICATION_JSON))
                .andExpect(content().string("{\"status\":\"" + state + "\"}"))
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
    }
}
