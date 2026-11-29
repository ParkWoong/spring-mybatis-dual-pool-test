package io.github.parkwoong.dualpool;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import io.github.parkwoong.dualpool.mapper.audit.AuditMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class ItemController {
    private static final Logger log = LoggerFactory.getLogger(ItemController.class);

    private final ItemService itemService;
    private final AuditMapper auditMapper;
    private final HikariDataSource businessDataSource;
    private final HikariDataSource auditDataSource;
    private final BenchmarkMetrics metrics;

    public ItemController(
            ItemService itemService,
            AuditMapper auditMapper,
            @Qualifier("businessDataSource") HikariDataSource businessDataSource,
            @Qualifier("auditDataSource") HikariDataSource auditDataSource,
            BenchmarkMetrics metrics) {
        this.itemService = itemService;
        this.auditMapper = auditMapper;
        this.businessDataSource = businessDataSource;
        this.auditDataSource = auditDataSource;
        this.metrics = metrics;
    }

    @GetMapping("/api/items/{id}")
    public ResponseEntity<Item> item(@PathVariable long id) {
        Item item = itemService.findById(id);
        return item == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(item);
    }

    @GetMapping("/api/audit/count")
    public Map<String, Integer> auditCount() {
        int count = auditMapper.count();
        log.info("audit count pool={} count={}", auditDataSource.getPoolName(), count);
        Map<String, Integer> result = new LinkedHashMap<>();
        result.put("count", count);
        return result;
    }

    @GetMapping("/api/pools")
    public Map<String, Map<String, Object>> pools() {
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        result.put("business", poolState(businessDataSource));
        result.put("audit", poolState(auditDataSource));
        return result;
    }

    @GetMapping("/api/bench/metrics")
    public Map<String, Long> metrics() {
        return metrics.snapshot();
    }

    private static Map<String, Object> poolState(HikariDataSource dataSource) {
        HikariPoolMXBean pool = dataSource.getHikariPoolMXBean();
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("name", dataSource.getPoolName());
        state.put("active", pool == null ? 0 : pool.getActiveConnections());
        state.put("idle", pool == null ? 0 : pool.getIdleConnections());
        state.put("waiting", pool == null ? 0 : pool.getThreadsAwaitingConnection());
        return state;
    }
}
