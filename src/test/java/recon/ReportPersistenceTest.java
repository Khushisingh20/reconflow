package recon;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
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
class ReportPersistenceTest {
    private static final String URL = "/api/v1/reconciliations";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    private MockMultipartHttpServletRequestBuilder upload(String id, int amount) {
        String prefix = "id,currency,amount\n" + id + ",USD,";
        return multipart(URL).file("ledger", (prefix + "1").getBytes(StandardCharsets.UTF_8))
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
    void rejectsInvalidQueriesAndUnknownIds() throws Exception {
        mvc.perform(get(URL + "/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get(URL).param("page", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get(URL).param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get(URL).param("status", "OTHER")).andExpect(status().isBadRequest());
        mvc.perform(upload("P", 1).header("Idempotency-Key", "bad key")).andExpect(status().isBadRequest());
    }
}
