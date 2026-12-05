package com.example.domains.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Where domains and sites live. {@link InMemoryDomainStore} keeps the example self-contained; in production this is two tables with a
 * unique index on each hostname and an index on (verified, last_checked_at) for the re-check job.
 */
public interface DomainStore {

  CustomDomain save(CustomDomain domain);

  Optional<CustomDomain> findDomain(String id);

  /** A domain can be added, unverified, by several accounts (only one can own the TXT record), so look up by hostname AND verified. */
  Optional<CustomDomain> findVerifiedDomain(String hostname);

  List<CustomDomain> domainsOf(String accountId);

  /** Verified domains not checked since {@code checkedBefore}, oldest first. */
  List<CustomDomain> dueForRecheck(Instant checkedBefore, int limit);

  Site save(Site site);

  Optional<Site> findSite(String hostname);

  List<Site> sitesOf(String domainId);
}
