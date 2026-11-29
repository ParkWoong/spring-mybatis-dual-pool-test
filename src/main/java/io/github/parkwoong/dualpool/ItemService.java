package io.github.parkwoong.dualpool;

import com.zaxxer.hikari.HikariDataSource;
import io.github.parkwoong.dualpool.mapper.audit.AuditMapper;
import io.github.parkwoong.dualpool.mapper.business.ItemMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class ItemService {
    private static final Logger log = LoggerFactory.getLogger(ItemService.class);

    private final ItemMapper itemMapper;
    private final AuditMapper auditMapper;
    private final HikariDataSource businessDataSource;
    private final HikariDataSource auditDataSource;
    private final BenchmarkMetrics metrics;

    public ItemService(
            ItemMapper itemMapper,
            AuditMapper auditMapper,
            @Qualifier("businessDataSource") HikariDataSource businessDataSource,
            @Qualifier("auditDataSource") HikariDataSource auditDataSource,
            BenchmarkMetrics metrics) {
        this.itemMapper = itemMapper;
        this.auditMapper = auditMapper;
        this.businessDataSource = businessDataSource;
        this.auditDataSource = auditDataSource;
        this.metrics = metrics;
    }

    public Item findById(long id) {
        long readStarted = System.nanoTime();
        Item item;
        try {
            item = itemMapper.findById(id);
            metrics.read(true, System.nanoTime() - readStarted);
        } catch (RuntimeException error) {
            metrics.read(false, System.nanoTime() - readStarted);
            throw error;
        }
        log.info("item lookup id={} pool={} found={}",
                id, businessDataSource.getPoolName(), item != null);
        if (item == null) {
            return null;
        }

        long auditStarted = System.nanoTime();
        try {
            auditMapper.insert(id);
            metrics.audit(true, System.nanoTime() - auditStarted);
            log.info("audit saved id={} pool={}", id, auditDataSource.getPoolName());
        } catch (RuntimeException error) {
            metrics.audit(false, System.nanoTime() - auditStarted);
            log.warn("audit skipped id={} pool={} reason={}",
                    id, auditDataSource.getPoolName(), error.getClass().getSimpleName());
        }
        return item;
    }
}
