package io.github.parkwoong.dualpool;

import com.zaxxer.hikari.HikariDataSource;
import io.github.parkwoong.dualpool.mapper.audit.AuditMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class DualPoolTest {
    @Autowired private MockMvc mvc;
    @Autowired private AuditMapper auditMapper;
    @Autowired @Qualifier("businessDataSource") private HikariDataSource businessDataSource;
    @Autowired @Qualifier("auditDataSource") private HikariDataSource auditDataSource;

    @Test
    void businessStillRespondsWhenAuditPoolFails() throws Exception {
        assertNotSame(businessDataSource, auditDataSource);
        assertEquals("business-pool", businessDataSource.getPoolName());
        assertEquals("audit-pool", auditDataSource.getPoolName());

        mvc.perform(get("/api/items/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("sample item"));
        assertEquals(1, auditMapper.count());

        mvc.perform(get("/api/pools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.business.name").value("business-pool"))
                .andExpect(jsonPath("$.audit.name").value("audit-pool"));

        auditDataSource.close();
        mvc.perform(get("/api/items/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }
}
