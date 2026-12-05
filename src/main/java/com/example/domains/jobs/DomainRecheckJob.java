package com.example.domains.jobs;

import com.example.domains.DomainProperties;
import com.example.domains.DomainProperties.RecheckMode;
import com.example.domains.domain.CustomDomain;
import com.example.domains.domain.DomainService;
import com.example.domains.domain.DomainService.RecheckOutcome;
import com.example.domains.domain.DomainStore;
import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Domains change hands. A customer who lets a domain lapse, or moves it elsewhere, shouldn't keep a working site (and certificates) on
 * it. Every 15 minutes this re-checks a small batch of verified domains whose last check is older than the interval.
 */
@Component
public class DomainRecheckJob {

  private static final Logger log = LoggerFactory.getLogger(DomainRecheckJob.class);

  private final DomainStore store;
  private final DomainService domains;
  private final DomainProperties.Recheck settings;
  private final Clock clock;

  public DomainRecheckJob(DomainStore store, DomainService domains, DomainProperties properties, Clock clock) {
    this.store = store;
    this.domains = domains;
    this.settings = properties.recheck();
    this.clock = clock;
  }

  @Scheduled(cron = "0 */15 * * * *", zone = "UTC")
  public Map<RecheckOutcome, Integer> run() {
    Map<RecheckOutcome, Integer> counts = new EnumMap<>(RecheckOutcome.class);
    if (settings.mode() == RecheckMode.OFF) {
      return counts;
    }
    var due = store.dueForRecheck(clock.instant().minus(Duration.ofMinutes(settings.intervalMinutes())), settings.batchSize());
    for (CustomDomain domain : due) {
      try {
        counts.merge(domains.recheck(domain, settings.mode()), 1, Integer::sum);
      } catch (RuntimeException e) {
        log.warn("Re-check of {} failed", domain.hostname(), e);
      }
    }
    if (!due.isEmpty()) {
      log.info("Domain re-check ({}): {}", settings.mode(), counts);
    }
    return counts;
  }
}
