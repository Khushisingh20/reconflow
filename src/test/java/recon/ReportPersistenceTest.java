package recon;

import org.springframework.test.context.jdbc.Sql;
import org.springframework.security.test.context.support.WithMockUser;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(username = "test-analyst", roles = "ANALYST")
@Sql("classpath:analyst.sql")
class ReportPersistenceTest {
    private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder analystUpload() {
        var request = multipart(URL);
        request.with(csrf()).with(user("test-analyst").roles("ANALYST"));
        return request;
    }

    private static final String URL = "/api/v1/reconciliations";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    private MockMultipartHttpServletRequestBuilder upload(String id, int amount) {
        String prefix = "id,currency,amount\n" + id + ",USD,";
        return analystUpload().file("ledger", (prefix + "1").getBytes(StandardCharsets.UTF_8))
                .file("settlement", (prefix + amount).getBytes(StandardCharsets.UTF_8));
    }

    private String submit(String id, String key) throws Exception {
        var request = upload(id, 1);
        if (key != null) request.header("Idempotency-Key", key);
        var result = mvc.perform(request).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray()).get("id").asText();
    }

    @Test
    void concurrentRetriesStoreExactlyOneReportAndResult() throws Exception {
        String key = UUID.randomUUID().toString();
        var barrier = new CyclicBarrier(6);
        try (var executor = Executors.newFixedThreadPool(6)) {
            var calls = IntStream.range(0, 6).mapToObj(i -> executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return submit(key, key);
            })).toList();
            String id = calls.getFirst().get(30, TimeUnit.SECONDS);
            for (var call : calls) assertEquals(id, call.get(30, TimeUnit.SECONDS));
            assertEquals(1, jdbc.queryForObject("select count(*) from reconciliation where request_key = ?",
                    Integer.class, "key:" + key));
            assertEquals(1, jdbc.queryForObject("select count(*) from transaction_result where id = ?",
                    Integer.class, key));
            mvc.perform(upload(key, 2).header("Idempotency-Key", key)).andExpect(status().isConflict());
            mvc.perform(get(URL + "/" + id)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("MATCHED"))
                    .andExpect(jsonPath("$.results[0].id").value(key))
                    .andExpect(jsonPath("$.results[0].status").value("MATCH"));
        }
    }

    @Test
    void deduplicatesUnkeyedUploadsAndFiltersPages() throws Exception {
        String reference = UUID.randomUUID().toString();
        assertEquals(submit(reference, null), submit(reference, null));
        mvc.perform(upload(reference, 2)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HAS_EXCEPTIONS"));
        submit(UUID.randomUUID().toString(), null);
        mvc.perform(get(URL).param("status", "MATCHED").param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page.number").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].status").value("MATCHED"))
                .andExpect(jsonPath("$.content[0].results").doesNotExist());
        mvc.perform(get(URL).param("status", "HAS_EXCEPTIONS"))
                .andExpect(jsonPath("$.content[0].status").value("HAS_EXCEPTIONS"));
    }

    @Test
    void persistsExactAmountsAndAllDuplicateSources() throws Exception {
        String header = "id,currency,amount\n";
        var response = mvc.perform(analystUpload()
                .file("ledger", (header + "A,USD,99999999999999.98\nB,EUR,5\nC,USD,1\nD,EUR,1\nD,EUR,2").getBytes())
                .file("settlement", (header + "A,USD,99999999999999.99\nB,USD,5\nD,EUR,1\nD,EUR,2.00").getBytes())
                .header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isOk()).andReturn();
        var id = json.readTree(response.getResponse().getContentAsByteArray()).get("id").asText();
        mvc.perform(get(URL + "/" + id))
                .andExpect(jsonPath("$.results[0].ledger[0].amount").value("99999999999999.98"))
                .andExpect(jsonPath("$.results[0].difference").value("-0.01"))
                .andExpect(jsonPath("$.results[1].difference").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.results[2].settlement").isEmpty())
                .andExpect(jsonPath("$.results[2].difference").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.results[3].ledger.length()").value(2))
                .andExpect(jsonPath("$.results[3].settlement[1].amount").value("2.00"))
                .andExpect(jsonPath("$.results[3].difference").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void demoCoversAllOutcomes() throws Exception {
        Path samples = Path.of("frontend/public/samples");
        mvc.perform(analystUpload()
                .file("ledger", Files.readAllBytes(samples.resolve("demo-ledger.csv")))
                .file("settlement", Files.readAllBytes(samples.resolve("demo-settlement.csv"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(1000))
                .andExpect(jsonPath("$.matchedCount").value(950))
                .andExpect(jsonPath("$.mismatchCount").value(20))
                .andExpect(jsonPath("$.duplicateCount").value(10))
                .andExpect(jsonPath("$.missingLedgerCount").value(10))
                .andExpect(jsonPath("$.missingSettlementCount").value(10))
                .andExpect(jsonPath("$.results[95].status").value("AMOUNT_MISMATCH"))
                .andExpect(jsonPath("$.results[96].status").value("CURRENCY_MISMATCH"));
    }

    @Test
    void rejectsInvalidQueriesAndUnknownIds() throws Exception {
        mvc.perform(get(URL + "/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get(URL).param("page", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get(URL).param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get(URL).param("status", "OTHER")).andExpect(status().isBadRequest());
        mvc.perform(upload("P", 1).header("Idempotency-Key", "bad key")).andExpect(status().isBadRequest());
    }
}
