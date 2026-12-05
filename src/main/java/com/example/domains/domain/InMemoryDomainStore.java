package com.example.domains.domain;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class InMemoryDomainStore implements DomainStore {

  private final Map<String, CustomDomain> domains = new ConcurrentHashMap<>();
  private final Map<String, Site> sitesByHostname = new ConcurrentHashMap<>();

  @Override
  public CustomDomain save(CustomDomain domain) {
    domains.put(domain.id(), domain);
    return domain;
  }

  @Override
  public Optional<CustomDomain> findDomain(String id) {
    return Optional.ofNullable(domains.get(id));
  }

  @Override
  public Optional<CustomDomain> findVerifiedDomain(String hostname) {
    return domains.values().stream().filter(d -> d.verified() && d.hostname().equals(hostname)).findFirst();
  }

  @Override
  public List<CustomDomain> domainsOf(String accountId) {
    return domains.values().stream().filter(d -> d.accountId().equals(accountId)).toList();
  }

  @Override
  public List<CustomDomain> dueForRecheck(Instant checkedBefore, int limit) {
    return domains.values().stream()
          .filter(d -> d.verified() && (d.lastCheckedAt() == null || d.lastCheckedAt().isBefore(checkedBefore)))
          .sorted(Comparator.comparing(CustomDomain::lastCheckedAt, Comparator.nullsFirst(Comparator.naturalOrder())))
          .limit(limit)
          .toList();
  }

  @Override
  public Site save(Site site) {
    sitesByHostname.put(site.hostname(), site);
    return site;
  }

  @Override
  public Optional<Site> findSite(String hostname) {
    return Optional.ofNullable(sitesByHostname.get(hostname));
  }

  @Override
  public List<Site> sitesOf(String domainId) {
    return sitesByHostname.values().stream().filter(s -> s.domainId().equals(domainId)).toList();
  }
}
