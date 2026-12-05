package com.example.domains.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.domains.DomainProperties.RecheckMode;
import com.example.domains.TestSupport;
import com.example.domains.domain.DomainService.RecheckOutcome;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DomainRecheckJobTest {

  @Test
  void run_ChecksOnlyDomainsDueForACheck() {
    TestSupport t = new TestSupport();
    t.verifiedSite();
    DomainRecheckJob job = new DomainRecheckJob(t.store, t.service, t.properties, t.clock);

    assertThat(job.run()).isEmpty();                     // just verified: not due

    t.clock.advanceDays(2);
    assertThat(job.run()).isEqualTo(Map.of(RecheckOutcome.STILL_VERIFIED, 1));
    assertThat(job.run()).isEmpty();                     // checked a moment ago
  }

  @Test
  void run_OffDoesNothing() {
    TestSupport t = new TestSupport(false, null, RecheckMode.OFF);
    t.verifiedSite();
    t.clock.advanceDays(2);

    assertThat(new DomainRecheckJob(t.store, t.service, t.properties, t.clock).run()).isEmpty();
  }
}
