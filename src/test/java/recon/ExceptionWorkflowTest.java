package recon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ExceptionWorkflowTest {
    static final String ROOT = "/api/v1/exceptions", REPORTS = "/api/v1/reconciliations";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    final String maker = UUID.randomUUID().toString(), reviewer = UUID.randomUUID().toString();
    final String other = UUID.randomUUID().toString();
    String path, report;
    JsonNode original;

    @BeforeEach
    void setup() throws Exception {
        db.update("""
                INSERT INTO app_account(username,password_hash,role)
                VALUES (?, '!', 'ANALYST'), (?, '!', 'REVIEWER'), (?, '!', 'REVIEWER')
                """, maker, reviewer, other);
        String header = "id,currency,amount\n";
        original = body(mvc.perform(multipart(REPORTS)
                .file("ledger",(header+"Match,USD,1\nBad,EUR,2.13\nBad,EUR,2.14\nOther,USD,1").getBytes())
                .file("settlement",(header+"Match,USD,1\nBad,EUR,2").getBytes())
                .with(user(maker).roles("ANALYST")).with(csrf())).andExpect(status().isOk()));
        report = REPORTS+"/"+original.get("id").asText();
        var cases = body(mvc.perform(get(ROOT).param("q","bad").param("reason","DUPLICATE_ID")
                .param("size","1").with(user(maker).roles("ANALYST")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)));
        path = ROOT+"/"+cases.at("/content/0/id").asText();
    }

    JsonNode body(ResultActions response) throws Exception {
        return json.readTree(response.andReturn().getResponse().getContentAsByteArray());
    }

    ResultActions send(String actor, String role, String action, Object request) throws Exception {
        return mvc.perform(post(path+"/"+action).with(user(actor).roles(role)).with(csrf())
                .contentType("application/json").content(json.writeValueAsBytes(request)));
    }

    ResultActions submit(int version, String assigned, String text) throws Exception {
        return send(maker,"ANALYST","submit",Map.of("version",version,"reviewer",assigned,"comments",text));
    }

    ResultActions decide(String actor, int version, String decision, String text) throws Exception {
        return send(actor,"REVIEWER","decision",Map.of("version",version,"decision",decision,"comments",text));
    }

    @Test
    void rejectionCorrectionAndApprovalPreserveFinancialResultsAndAudit() throws Exception {
        mvc.perform(get(ROOT+"/stats").with(user(maker).roles("ANALYST"))).andExpect(jsonPath("$.open").value(2));
        submit(0,reviewer,"  ").andExpect(status().isBadRequest());
        submit(0,maker,"Self").andExpect(status().isBadRequest());
        submit(0,reviewer,"Check batch").andExpect(status().isOk());
        submit(0,reviewer,"Repeat").andExpect(status().isConflict());
        decide(reviewer,1,"REJECT"," ").andExpect(status().isBadRequest());
        decide(reviewer,1,"REJECT","Need reference").andExpect(jsonPath("$.item.status").value("REJECTED"));
        submit(2,reviewer,"Reference 123").andExpect(status().isOk());
        decide(reviewer,1,"APPROVE","").andExpect(status().isConflict());
        decide(reviewer,3,"APPROVE","Verified").andExpect(status().isOk())
                .andExpect(jsonPath("$.item.status").value("RESOLVED"))
                .andExpect(jsonPath("$.events.length()").value(5))
                .andExpect(jsonPath("$.events[0].newStatus").value("OPEN"))
                .andExpect(jsonPath("$.events[1].actor").value(maker))
                .andExpect(jsonPath("$.events[2].comments").value("Need reference"))
                .andExpect(jsonPath("$.events[3].previousStatus").value("REJECTED"))
                .andExpect(jsonPath("$.events[4].actor").value(reviewer))
                .andExpect(jsonPath("$.events[4].timestamp").isNotEmpty());
        assertEquals(original,body(mvc.perform(get(report).with(user(maker).roles("ANALYST")))));
        assertThrows(DataAccessException.class,()->db.update("UPDATE exception_event SET comments='edit' WHERE false"));
        assertThrows(DataAccessException.class,()->db.update("DELETE FROM exception_event WHERE false"));
    }

    @Test
    void leastPrivilegeAcrossAssignmentChanges() throws Exception {
        mvc.perform(get(ROOT)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).with(user(other).roles("ANALYST"))).andExpect(status().isNotFound());
        mvc.perform(get(path).with(user(reviewer).roles("REVIEWER"))).andExpect(status().isNotFound());
        send(other,"ANALYST","submit",Map.of("version",0,"reviewer",reviewer,"comments","X"))
                .andExpect(status().isNotFound());
        submit(0,reviewer,"Review").andExpect(status().isOk());
        mvc.perform(get(path).with(user(reviewer).roles("REVIEWER")))
                .andExpect(jsonPath("$.transaction.ledger.length()").value(2))
                .andExpect(jsonPath("$.transaction.settlement.length()").value(1))
                .andExpect(jsonPath("$.transaction.id").value("Bad"))
                .andExpect(jsonPath("$.item.reportId").doesNotExist());
        mvc.perform(get(report).with(user(reviewer).roles("REVIEWER"))).andExpect(status().isNotFound());
        mvc.perform(get(ROOT).with(user(reviewer).roles("REVIEWER"))).andExpect(jsonPath("$.totalElements").value(1));
        decide(other,1,"APPROVE","").andExpect(status().isNotFound());
        for (String role : new String[]{"ADMIN","ANALYST"}) {
            send(maker,role,"decision",Map.of("version",1,"decision","APPROVE")).andExpect(status().isForbidden());
        }
        decide(reviewer,1,"REJECT","Correct").andExpect(status().isOk());
        submit(2,other,"Revised").andExpect(status().isOk());
        mvc.perform(get(path).with(user(reviewer).roles("REVIEWER"))).andExpect(status().isNotFound());
        // Simulate an inconsistent legacy assignment after a role change.
        db.update("UPDATE exception_case SET reviewer=? WHERE status='PENDING_REVIEW' AND report_id=?",maker,UUID.fromString(original.get("id").asText()));
        decide(maker,3,"APPROVE","").andExpect(status().isForbidden());
    }

    @Test
    void onlyOneConcurrentDecisionCommits() throws Exception {
        submit(0,reviewer,"Review").andExpect(status().isOk());
        var barrier = new CyclicBarrier(2);
        try(var pool = Executors.newFixedThreadPool(2)) {
            var calls = java.util.stream.Stream.of("APPROVE","REJECT").map(action -> pool.submit(()->{
                barrier.await(10,TimeUnit.SECONDS);
                return decide(reviewer,1,action,"Checked").andReturn().getResponse().getStatus();
            })).toList();
            var codes = new java.util.ArrayList<Integer>();
            for(var call:calls) codes.add(call.get(20,TimeUnit.SECONDS));
            codes.sort(null);
            assertEquals(java.util.List.of(200,409),codes);
        }
        mvc.perform(get(path).with(user(maker).roles("ANALYST"))).andExpect(jsonPath("$.events.length()").value(3));
    }
}
