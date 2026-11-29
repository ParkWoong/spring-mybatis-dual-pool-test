package io.github.parkwoong.dualpool;

import com.zaxxer.hikari.HikariDataSource;
import io.github.parkwoong.dualpool.mapper.audit.AuditMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

abstract class AbstractPoolBenchmark {
    private static final int REQUESTS = 32;
    private static final int WORKERS = 8;

    @Autowired private MockMvc mvc;
    @Autowired private BenchmarkMetrics metrics;
    @Autowired private AuditMapper auditMapper;
    @Autowired @Qualifier("businessDataSource") private HikariDataSource businessDataSource;
    @Autowired @Qualifier("auditDataSource") private HikariDataSource auditDataSource;

    abstract String mode();

    @Test
    void compareHealthyAndAuditStall() throws Exception {
        boolean shared = mode().equals("shared");
        assertEquals(shared, businessDataSource == auditDataSource);
        assertEquals(3, shared ? businessDataSource.getMaximumPoolSize()
                : businessDataSource.getMaximumPoolSize() + auditDataSource.getMaximumPoolSize());
        assertEquals(200, mvc.perform(get("/api/items/1")).andReturn().getResponse().getStatus());
        ExecutorService workers = Executors.newFixedThreadPool(WORKERS + 3);
        try {
            measure(workers, false);
            measure(workers, true);
        } finally {
            workers.shutdownNow();
        }
    }

    private void measure(ExecutorService workers, boolean stalled) throws Exception {
        int rowsBefore = auditMapper.count();
        List<Future<?>> holds = new ArrayList<>();
        if (stalled) {
            CountDownLatch acquired = new CountDownLatch(mode().equals("shared") ? 3 : 1);
            for (int index = 0; index < 3; index++) {
                holds.add(workers.submit(() -> {
                    try (Connection connection = auditDataSource.getConnection();
                         Statement statement = connection.createStatement();
                         ResultSet row = statement.executeQuery("SELECT 1")) {
                        row.next();
                        acquired.countDown();
                        Thread.sleep(4000);
                    } catch (Exception ignored) {
                        // Split mode has one audit slot; the other holders time out in its queue.
                    }
                }));
            }
            assertTrue(acquired.await(2, TimeUnit.SECONDS), "audit pool did not saturate");
        }

        Map<String, Long> before = metrics.snapshot();
        long started = System.nanoTime();
        List<Future<Result>> futures = new ArrayList<>();
        for (int index = 0; index < REQUESTS; index++) {
            futures.add(workers.submit(new Callable<Result>() {
                @Override
                public Result call() {
                    long beginning = System.nanoTime();
                    try {
                        int status = mvc.perform(get("/api/items/1")).andReturn().getResponse().getStatus();
                        return new Result(status, (System.nanoTime() - beginning) / 1_000_000.0);
                    } catch (Exception error) {
                        return new Result(500, (System.nanoTime() - beginning) / 1_000_000.0);
                    }
                }
            }));
        }
        int good = 0;
        List<Double> timings = new ArrayList<>();
        for (Future<Result> future : futures) {
            Result result = future.get();
            if (result.status == 200) good++;
            timings.add(result.millis);
        }
        double wallSeconds = (System.nanoTime() - started) / 1_000_000_000.0;
        for (Future<?> hold : holds) hold.get();
        Map<String, Long> after = metrics.snapshot();
        int written = auditMapper.count() - rowsBefore;
        Collections.sort(timings);

        String json = String.format(java.util.Locale.ROOT,
                "{\"mode\":\"%s\",\"scenario\":\"%s\",\"requests\":%d,\"http200\":%d," +
                "\"p50Ms\":%.1f,\"p95Ms\":%.1f,\"wallSeconds\":%.2f," +
                "\"readSuccess\":%d,\"readFailure\":%d,\"auditSuccess\":%d," +
                "\"auditFailure\":%d,\"auditRows\":%d,\"readElapsedMs\":%d,\"auditElapsedMs\":%d}",
                mode(), stalled ? "audit-stall" : "healthy", REQUESTS, good,
                timings.get(15), timings.get(30), wallSeconds,
                delta(before, after, "readSuccess"), delta(before, after, "readFailure"),
                delta(before, after, "auditSuccess"), delta(before, after, "auditFailure"),
                written, delta(before, after, "readElapsedMs"), delta(before, after, "auditElapsedMs"));
        Files.write(Paths.get("target", "benchmark-" + mode() + "-" + (stalled ? "stall" : "healthy") + ".json"),
                json.getBytes(StandardCharsets.UTF_8));
        System.out.println("BENCH_RESULT " + json);
        if (!stalled) assertEquals(REQUESTS, good);
        if (stalled && !mode().equals("shared")) assertEquals(REQUESTS, good);
    }

    private long delta(Map<String, Long> before, Map<String, Long> after, String key) {
        return after.get(key) - before.get(key);
    }

    private static class Result {
        final int status;
        final double millis;
        Result(int status, double millis) {
            this.status = status;
            this.millis = millis;
        }
    }
}
