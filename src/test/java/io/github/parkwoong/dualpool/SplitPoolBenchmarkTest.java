package io.github.parkwoong.dualpool;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "sample.datasource.business.jdbc-url=jdbc:h2:mem:splitbench;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=1000",
        "sample.datasource.audit.jdbc-url=jdbc:h2:mem:splitbench;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=1000"
})
@AutoConfigureMockMvc
class SplitPoolBenchmarkTest extends AbstractPoolBenchmark {
    @Override String mode() { return "split"; }
}
