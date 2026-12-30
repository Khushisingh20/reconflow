package recon;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AccountSecurityTest {
    private static final String AUTH = "/api/v1/auth/";
    private static final String REPORTS = "/api/v1/reconciliations";
    private static final String ADMIN = "/api/v1/admin/accounts";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    @Test
    void readinessDoesNotCreateSessions() throws Exception {
        var result = mvc.perform(get("/healthz")).andExpect(status().isOk())
                .andExpect(content().string("ok")).andReturn();
        assertNull(result.getRequest().getSession(false));
    }

    @Test
    void registrationLoginAndLogout() throws Exception {
        String name = "u" + UUID.randomUUID();
        String secret = UUID.randomUUID().toString();
        String registration = json.writeValueAsString(Map.of("username", name, "password", secret));
        mvc.perform(get(REPORTS)).andExpect(status().isUnauthorized());
        mvc.perform(post(AUTH + "register").contentType("application/json").content(registration))
                .andExpect(status().isForbidden());
        for (String role : new String[]{"REVIEWER","ADMIN"}) {
            mvc.perform(post(AUTH + "register").with(csrf()).contentType("application/json")
                    .content(json.writeValueAsString(Map.of("username", name, "password", secret, "role", role))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(AUTH + "register").with(csrf()).contentType("application/json").content(registration))
                .andExpect(status().isCreated());
        assertTrue(db.queryForObject("select password_hash from app_account where username=?", String.class, name)
                .startsWith("$2"));
        mvc.perform(post(AUTH + "register").with(csrf()).contentType("application/json").content(registration))
                .andExpect(status().isConflict());
        mvc.perform(post(AUTH + "login").with(csrf()).param("username",name).param("password","wrong"))
                .andExpect(status().isUnauthorized());
        var session = (MockHttpSession) mvc.perform(post(AUTH + "login").with(csrf())
                .param("username",name).param("password",secret)).andExpect(status().isNoContent())
                .andReturn().getRequest().getSession(false);
        mvc.perform(get(AUTH + "session").session(session)).andExpect(jsonPath("$.role").value("ANALYST"));
        mvc.perform(get(ADMIN).session(session)).andExpect(status().isForbidden());
        mvc.perform(post(AUTH + "role").session(session).with(csrf()).param("role","ADMIN"))
                .andExpect(status().isForbidden());
        mvc.perform(post(AUTH + "logout").session(session)).andExpect(status().isForbidden());
        mvc.perform(post(AUTH + "logout").session(session).with(csrf())).andExpect(status().isNoContent());
        assertTrue(session.isInvalid());
    }

    private String submit(String name, String key) throws Exception {
        var request = multipart(REPORTS).file("ledger","id,currency,amount\nP,USD,1".getBytes())
                .file("settlement","id,currency,amount".getBytes())
                .with(user(name).roles("ANALYST")).with(csrf());
        if (key != null) request.header("Idempotency-Key",key);
        var response = mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).get("id").asText();
    }

    @Test
    void scopesKeysHistoryAndDetailsIncludingPrivilegedUsers() throws Exception {
        String a = UUID.randomUUID().toString(), b = UUID.randomUUID().toString();
        db.update("insert into app_account(username,password_hash) values (?, '!'),(?, '!')",a,b);
        String first = submit(a,"batch");
        assertEquals(first,submit(a,"batch"));
        assertNotEquals(first,submit(b,"batch"));
        assertNotEquals(submit(a,null), submit(b,null));
        for (String role : new String[]{"ANALYST","REVIEWER","ADMIN"}) {
            mvc.perform(get(REPORTS + "/" + first).with(user(b).roles(role))).andExpect(status().isNotFound());
            mvc.perform(get(REPORTS).param("status","HAS_EXCEPTIONS").with(user(b).roles(role)))
                    .andExpect(jsonPath("$.page.totalElements").value(2));
        }
        mvc.perform(get(REPORTS + "/" + first).with(user(a).roles("REVIEWER"))).andExpect(status().isOk());
        mvc.perform(multipart(REPORTS).with(user(b).roles("REVIEWER")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(multipart(REPORTS).with(user(b).roles("ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN).with(user(b).roles("REVIEWER"))).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN).with(user(b).roles("ADMIN"))).andExpect(status().isOk());
        db.update("update reconciliation set owner_name = null where id=?", UUID.fromString(first));
        mvc.perform(get(REPORTS + "/" + first).with(user(a).roles("ADMIN"))).andExpect(status().isNotFound());
    }
}
