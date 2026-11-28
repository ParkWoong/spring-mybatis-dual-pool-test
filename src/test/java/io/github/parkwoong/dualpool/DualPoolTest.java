package io.github.parkwoong.dualpool;

import com.zaxxer.hikari.HikariDataSource;
import io.github.parkwoong.dualpool.mapper.audit.AuditMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class DualPoolTest {
    @Autowired private MockMvc mvc;
    @Autowired private AuditMapper auditMapper;
    @Autowired @Qualifier("businessDataSource") private HikariDataSource businessDataSource;
    @Autowired @Qualifier("auditDataSource") private HikariDataSource auditDataSource;

    @Test
    void businessStillRespondsWhenAuditPoolFails(CapturedOutput output) throws Exception {
        assertNotSame(businessDataSource, auditDataSource);
        assertEquals("business-pool", businessDataSource.getPoolName());
        assertEquals("audit-pool", auditDataSource.getPoolName());

        mvc.perform(get("/api/items/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("sample item"));
        assertEquals(1, auditMapper.count());
        mvc.perform(get("/api/audit/count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));
        assertTrue(output.getOut().contains("item lookup id=1 pool=business-pool found=true"));
        assertTrue(output.getOut().contains("audit saved id=1 pool=audit-pool"));
        assertTrue(output.getOut().contains("audit count pool=audit-pool count=1"));

        mvc.perform(get("/api/pools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.business.name").value("business-pool"))
                .andExpect(jsonPath("$.audit.name").value("audit-pool"));

        auditDataSource.close();
        assertThrows(RuntimeException.class, () -> auditMapper.count());
        mvc.perform(get("/api/items/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }
}
