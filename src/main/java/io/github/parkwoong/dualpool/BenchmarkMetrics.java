package io.github.parkwoong.dualpool;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

@Component
public class BenchmarkMetrics {
    private final LongAdder readSuccess = new LongAdder();
    private final LongAdder readFailure = new LongAdder();
    private final LongAdder auditSuccess = new LongAdder();
    private final LongAdder auditFailure = new LongAdder();
    private final LongAdder readNanos = new LongAdder();
    private final LongAdder auditNanos = new LongAdder();

    public void read(boolean success, long nanos) {
        (success ? readSuccess : readFailure).increment();
        readNanos.add(nanos);
    }

    public void audit(boolean success, long nanos) {
        (success ? auditSuccess : auditFailure).increment();
        auditNanos.add(nanos);
    }

    public Map<String, Long> snapshot() {
        Map<String, Long> values = new LinkedHashMap<>();
        values.put("readSuccess", readSuccess.sum());
        values.put("readFailure", readFailure.sum());
        values.put("auditSuccess", auditSuccess.sum());
        values.put("auditFailure", auditFailure.sum());
        values.put("readElapsedMs", readNanos.sum() / 1_000_000);
        values.put("auditElapsedMs", auditNanos.sum() / 1_000_000);
        return values;
    }
}
