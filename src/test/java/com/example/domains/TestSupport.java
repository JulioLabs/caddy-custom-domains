package com.example.domains;

import com.example.domains.DomainProperties.Recheck;
import com.example.domains.DomainProperties.RecheckMode;
import com.example.domains.dns.DnsLookup;
import com.example.domains.domain.CustomDomain;
import com.example.domains.domain.DomainService;
import com.example.domains.domain.InMemoryDomainStore;
import com.example.domains.domain.Site;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A DomainService wired to an in-memory store and a DNS whose answers each test sets. */
public class TestSupport {

  public final FakeDns dns = new FakeDns();
  public final InMemoryDomainStore store = new InMemoryDomainStore();
  public final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T00:00:00Z"));
  public final DomainProperties properties;
  public final DomainService service;

  public TestSupport() {
    this(false, null, RecheckMode.ON);
  }

  public TestSupport(boolean enforce, String proxySecret, RecheckMode mode) {
    properties = new DomainProperties(List.of("app.example.com", "example.com"), "proxy.example.com", "_domain-verify", enforce,
          proxySecret, new Recheck(mode, 1440, 3, 25));
    service = new DomainService(store, dns, properties, clock);
  }

  /** acme.test verified for account "a1", with a site on shop.acme.test. */
  public Site verifiedSite() {
    CustomDomain domain = service.addDomain("a1", "acme.test");
    dns.txt.put("_domain-verify.acme.test", domain.txtToken());
    service.verify("a1", domain.id());
    return service.addSite("a1", domain.id(), "shop.acme.test", "Acme Shop");
  }

  public static class FakeDns implements DnsLookup {
    public final Map<String, String> txt = new HashMap<>();
    public final Map<String, String> cname = new HashMap<>();
    public boolean failing;

    @Override
    public DnsCheck hasTxt(String name, String expectedValue) {
      if (failing) return DnsCheck.LOOKUP_FAILED;
      return expectedValue.equals(txt.get(name)) ? DnsCheck.FOUND : DnsCheck.NOT_FOUND;
    }

    @Override
    public DnsCheck hasCname(String hostname, String expectedTarget) {
      if (failing) return DnsCheck.LOOKUP_FAILED;
      return expectedTarget.equals(cname.get(hostname)) ? DnsCheck.FOUND : DnsCheck.NOT_FOUND;
    }
  }

  public static class MutableClock extends Clock {
    private Instant now;

    public MutableClock(Instant now) { this.now = now; }

    public void advanceDays(int days) { now = now.plusSeconds(days * 86400L); }

    @Override public Instant instant() { return now; }
    @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(java.time.ZoneId zone) { return this; }
  }
}
