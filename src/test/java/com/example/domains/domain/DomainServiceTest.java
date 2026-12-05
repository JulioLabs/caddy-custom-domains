package com.example.domains.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.domains.DomainProperties.RecheckMode;
import com.example.domains.TestSupport;
import com.example.domains.domain.DomainService.RecheckOutcome;
import org.junit.jupiter.api.Test;

class DomainServiceTest {

  private final TestSupport t = new TestSupport();
  private final DomainService service = t.service;

  @Test
  void addDomain_GivesTheTxtRecordAndCnameTarget() {
    CustomDomain domain = service.addDomain("a1", "https://Acme.test/");

    var dns = service.instructions(domain);

    assertThat(domain.hostname()).isEqualTo("acme.test");
    assertThat(domain.verified()).isFalse();
    assertThat(dns.txtName()).isEqualTo("_domain-verify.acme.test");
    assertThat(dns.txtValue()).hasSize(32);
    assertThat(dns.cnameTarget()).isEqualTo("proxy.example.com");
  }

  @Test
  void addDomain_RefusesThePlatformsOwnDomains() {
    assertThatThrownBy(() -> service.addDomain("a1", "evil.app.example.com")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.addDomain("a1", "example.com")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void verify_NeedsTheExactToken() {
    CustomDomain domain = service.addDomain("a1", "acme.test");
    t.dns.txt.put("_domain-verify.acme.test", "someone-elses-token");

    assertThat(service.verify("a1", domain.id())).isFalse();

    t.dns.txt.put("_domain-verify.acme.test", domain.txtToken());
    assertThat(service.verify("a1", domain.id())).isTrue();
  }

  @Test
  void verify_SecondAccountCannotTakeAVerifiedDomain() {
    t.verifiedSite();
    CustomDomain copy = service.addDomain("a2", "acme.test");
    t.dns.txt.put("_domain-verify.acme.test", copy.txtToken());

    assertThatThrownBy(() -> service.verify("a2", copy.id())).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void verify_OtherAccountsDomainIsUnknown() {
    CustomDomain domain = service.addDomain("a1", "acme.test");

    assertThatThrownBy(() -> service.verify("a2", domain.id())).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void addSite_OnlyUnderAVerifiedDomain() {
    CustomDomain domain = service.addDomain("a1", "acme.test");
    assertThatThrownBy(() -> service.addSite("a1", domain.id(), "shop.acme.test", "Shop")).isInstanceOf(IllegalStateException.class);

    t.dns.txt.put("_domain-verify.acme.test", domain.txtToken());
    service.verify("a1", domain.id());

    assertThatThrownBy(() -> service.addSite("a1", domain.id(), "shop.other.test", "Shop")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.addSite("a1", domain.id(), "notacme.test", "Shop")).isInstanceOf(IllegalArgumentException.class);
    assertThat(service.addSite("a1", domain.id(), "shop.acme.test", "Shop").hostname()).isEqualTo("shop.acme.test");
  }

  @Test
  void addSite_RecordsWhetherTheCnameIsInPlace() {
    t.dns.cname.put("shop.acme.test", "proxy.example.com");

    assertThat(t.verifiedSite().cnameOk()).isTrue();
  }

  @Test
  void certificateDecision_AllowsPlatformHostsAndLiveSitesOnly() {
    t.verifiedSite();

    assertThat(service.certificateDecision("app.example.com").allowed()).isTrue();
    assertThat(service.certificateDecision("shop.acme.test").allowed()).isTrue();
    assertThat(service.certificateDecision("SHOP.ACME.TEST").allowed()).isTrue();
    assertThat(service.certificateDecision("other.acme.test").allowed()).isFalse();   // no site there
    assertThat(service.certificateDecision("random.example.org").allowed()).isFalse();
    assertThat(service.certificateDecision("not a host").allowed()).isFalse();
    assertThat(service.certificateDecision(null).allowed()).isFalse();
  }

  @Test
  void certificateDecision_RefusesASwitchedOffDomain() {
    Site site = t.verifiedSite();
    t.store.findDomain(site.domainId()).orElseThrow().setServing(false);

    assertThat(service.certificateDecision("shop.acme.test").allowed()).isFalse();
    assertThat(service.resolveSite("shop.acme.test")).isEmpty();
  }

  @Test
  void recheck_UnverifiesOnlyAfterThreeMissesInARow() {
    Site site = t.verifiedSite();
    CustomDomain domain = t.store.findDomain(site.domainId()).orElseThrow();
    t.dns.txt.clear();

    assertThat(service.recheck(domain, RecheckMode.ON)).isEqualTo(RecheckOutcome.MISSED);
    assertThat(service.recheck(domain, RecheckMode.ON)).isEqualTo(RecheckOutcome.MISSED);
    assertThat(service.recheck(domain, RecheckMode.ON)).isEqualTo(RecheckOutcome.UNVERIFIED);
    assertThat(service.resolveSite("shop.acme.test")).isEmpty();
  }

  @Test
  void recheck_FoundRecordResetsTheMisses() {
    Site site = t.verifiedSite();
    CustomDomain domain = t.store.findDomain(site.domainId()).orElseThrow();
    String token = domain.txtToken();
    t.dns.txt.clear();
    service.recheck(domain, RecheckMode.ON);
    service.recheck(domain, RecheckMode.ON);

    t.dns.txt.put("_domain-verify.acme.test", token);
    assertThat(service.recheck(domain, RecheckMode.ON)).isEqualTo(RecheckOutcome.STILL_VERIFIED);
    assertThat(domain.txtMisses()).isZero();
  }

  @Test
  void recheck_FailedLookupNeverCountsAsAMiss() {
    Site site = t.verifiedSite();
    CustomDomain domain = t.store.findDomain(site.domainId()).orElseThrow();
    t.dns.failing = true;

    for (int i = 0; i < 5; i++) {
      assertThat(service.recheck(domain, RecheckMode.ON)).isEqualTo(RecheckOutcome.LOOKUP_FAILED);
    }
    assertThat(domain.verified()).isTrue();
    assertThat(domain.txtMisses()).isZero();
  }

  @Test
  void recheck_DryRunNeverUnverifies() {
    Site site = t.verifiedSite();
    CustomDomain domain = t.store.findDomain(site.domainId()).orElseThrow();
    t.dns.txt.clear();

    for (int i = 0; i < 5; i++) {
      service.recheck(domain, RecheckMode.DRY_RUN);
    }
    assertThat(domain.verified()).isTrue();
  }

  @Test
  void recheck_RefreshesTheSitesCnameStatus() {
    t.verifiedSite();
    CustomDomain domain = t.store.findVerifiedDomain("acme.test").orElseThrow();
    t.dns.cname.put("shop.acme.test", "proxy.example.com");

    service.recheck(domain, RecheckMode.ON);

    assertThat(t.store.findSite("shop.acme.test").orElseThrow().cnameOk()).isTrue();
  }
}
