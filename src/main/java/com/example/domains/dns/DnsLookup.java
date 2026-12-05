package com.example.domains.dns;

/** The two DNS questions custom domains need answered. */
public interface DnsLookup {

  /** Whether {@code name} has a TXT record with exactly {@code expectedValue}. */
  DnsCheck hasTxt(String name, String expectedValue);

  /** Whether {@code hostname} is a CNAME to {@code expectedTarget} (case and trailing dot ignored). */
  DnsCheck hasCname(String hostname, String expectedTarget);

  /**
   * FOUND and NOT_FOUND are answers. LOOKUP_FAILED (timeout, server failure) is not: never unverify a domain because of it, or one flaky
   * resolver takes customers' sites down.
   */
  enum DnsCheck { FOUND, NOT_FOUND, LOOKUP_FAILED }
}
