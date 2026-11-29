package io.github.parkwoong.dualpool;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

@RestController
@ConditionalOnProperty(name = "sample.benchmark.enabled", havingValue = "true")
public class AuditStallController {
    private final HikariDataSource auditDataSource;

    public AuditStallController(@Qualifier("auditDataSource") HikariDataSource auditDataSource) {
        this.auditDataSource = auditDataSource;
    }

    // Simulates a slow audit operation holding a connection without locking a table.
    @GetMapping("/api/bench/audit-stall")
    public String stall(@RequestParam(defaultValue = "4000") long millis) throws Exception {
        if (millis < 1 || millis > 10000) {
            throw new IllegalArgumentException("millis must be between 1 and 10000");
        }
        try (Connection connection = auditDataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT 1")) {
            result.next();
            Thread.sleep(millis);
        }
        return "ok";
    }
}
