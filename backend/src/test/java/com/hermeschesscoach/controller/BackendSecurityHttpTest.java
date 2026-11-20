package com.hermeschesscoach.controller;

import com.hermeschesscoach.AuthenticatedBackendTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class BackendSecurityHttpTest extends AuthenticatedBackendTest {
    @Autowired MockMvc mvc;

    @Test
    void unauthenticatedAndInvalidTokensCannotConsumeBodyOrReviewCapacity() throws Exception {
        mvc.perform(post("/api/reviews/jobs").contentType(MediaType.APPLICATION_JSON).content("x".repeat(70000)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(post("/api/reviews/analyze").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"pgn\":\"*\"}"))
                .andExpect(status().isUnauthorized()).andExpect(content().string(not(containsString("invalid"))));
    }

    @Test
    void jobsAreOwnedAcrossStatusResultAndCancellation() throws Exception {
        var submitted = mvc.perform(post("/api/reviews/jobs").header("Authorization", bearer("alice"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"pgn\":\"*\"}"))
                .andExpect(status().isAccepted()).andReturn();
        String id = new JsonMapper().readTree(submitted.getResponse().getContentAsString()).get("id").asString();
        for (String suffix : new String[]{"", "/result"}) {
            mvc.perform(get("/api/reviews/jobs/" + id + suffix).header("Authorization", bearer("bob")))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("JOB_FORBIDDEN"));
        }
        mvc.perform(delete("/api/reviews/jobs/" + id).header("Authorization", bearer("bob")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/reviews/jobs/" + id).header("Authorization", bearer("alice")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        mvc.perform(delete("/api/reviews/jobs/" + id).header("Authorization", bearer("alice")))
                .andExpect(status().isOk());
    }

    @Test
    void corsIsExplicitAndOperationsAreNotPublic() throws Exception {
        mvc.perform(options("/api/reviews/jobs").header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "POST").header("Access-Control-Request-Headers", "Authorization,Content-Type"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
        mvc.perform(options("/api/reviews/jobs").header("Origin", "https://untrusted.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden()).andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/metrics").header("Authorization", bearer("alice"))).andExpect(status().isForbidden());
    }
}
