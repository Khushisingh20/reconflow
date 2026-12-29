package recon;

import org.springframework.test.context.jdbc.Sql;
import org.springframework.security.test.context.support.WithMockUser;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(username = "test-analyst", roles = "ANALYST")
@Sql("classpath:analyst.sql")
class ReconciliationApiTest {
    private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder analystUpload() {
        var request = multipart(URL);
        request.with(csrf()).with(user("test-analyst").roles("ANALYST"));
        return request;
    }

    private static final String URL = "/api/v1/reconciliations";

    @Autowired
    MockMvc mvc;

    private MockMultipartFile sample(String name) throws Exception {
        return new MockMultipartFile(name, name + ".csv", "text/csv",
                Files.readAllBytes(Path.of("samples", name + ".csv")));
    }

    @Test
    void reconcilesSamples() throws Exception {
        mvc.perform(analystUpload().file(sample("ledger")).file(sample("settlement")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(6))
                .andExpect(jsonPath("$.results[3].id").value("P4"))
                .andExpect(jsonPath("$.results[3].status").value("DUPLICATE_ID"))
                .andExpect(jsonPath("$.matchedCount").value(1))
                .andExpect(jsonPath("$.mismatchCount").value(2))
                .andExpect(jsonPath("$.duplicateCount").value(1))
                .andExpect(jsonPath("$.missingLedgerCount").value(1))
                .andExpect(jsonPath("$.missingSettlementCount").value(1));
    }

    @Test
    void requiresBothFiles() throws Exception {
        mvc.perform(analystUpload().file(sample("ledger")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void rejectsInvalidCsv() throws Exception {
        mvc.perform(analystUpload().file("ledger", "id,currency,amount\nX,USD,0".getBytes())
                        .file(sample("settlement")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Invalid row 2"));
    }

    @Test
    void rejectsEmptyAndMalformedUtf8() throws Exception {
        for (byte[] bytes : new byte[][] {new byte[0], {(byte) 0xff}}) {
            mvc.perform(analystUpload().file(sample("ledger")).file("settlement", bytes))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void rejectsOversizedFiles() throws Exception {
        mvc.perform(analystUpload().file("ledger", new byte[1048577]).file(sample("settlement")))
                .andExpect(status().isPayloadTooLarge());
    }

    @Test
    void requiresMultipart() throws Exception {
        mvc.perform(post(URL).with(csrf()).contentType("text/plain")).andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void publishesUploadSchema() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + URL + "'].post.requestBody.content['multipart/form-data'].schema.properties.ledger").exists());
    }
}
