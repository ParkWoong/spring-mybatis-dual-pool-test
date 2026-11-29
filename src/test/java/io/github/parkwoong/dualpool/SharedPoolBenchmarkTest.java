package io.github.parkwoong.dualpool;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "sample.pool.mode=shared",
        "sample.datasource.business.pool-name=shared-pool",
        "sample.datasource.business.maximum-pool-size=3",
        "sample.datasource.business.jdbc-url=jdbc:h2:mem:sharedbench;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=1000"
})
@AutoConfigureMockMvc
class SharedPoolBenchmarkTest extends AbstractPoolBenchmark {
    @Override String mode() { return "shared"; }
}
