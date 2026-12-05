package com.example.domains.domain;

import java.time.Instant;

/**
 * A domain a customer owns, e.g. {@code example.com}. Ownership is proven once with a TXT record; after that the customer can put sites
 * on any hostname under it ({@code shop.example.com}, {@code blog.example.com}).
 */
public class CustomDomain {

  private final String id;
  private final String accountId;
  private final String hostname;
  private final String txtToken;
  private boolean verified;
  private Instant verifiedAt;
  /** False when you switch the domain off (e.g. a suspended account): no certificate, no pages, but nothing is deleted. */
  private boolean serving = true;
  private int txtMisses;
  private Instant lastCheckedAt;

  public CustomDomain(String id, String accountId, String hostname, String txtToken) {
    this.id = id;
    this.accountId = accountId;
    this.hostname = hostname;
    this.txtToken = txtToken;
  }

  public String id() { return id; }
  public String accountId() { return accountId; }
  public String hostname() { return hostname; }
  public String txtToken() { return txtToken; }
  public boolean verified() { return verified; }
  public Instant verifiedAt() { return verifiedAt; }
  public boolean serving() { return serving; }
  public int txtMisses() { return txtMisses; }
  public Instant lastCheckedAt() { return lastCheckedAt; }

  void markVerified(Instant now) {
    verified = true;
    verifiedAt = now;
    txtMisses = 0;
    lastCheckedAt = now;
  }

  void markUnverified(Instant now) {
    verified = false;
    lastCheckedAt = now;
  }

  void recordCheck(Instant now, int misses) {
    txtMisses = misses;
    lastCheckedAt = now;
  }

  public void setServing(boolean serving) {
    this.serving = serving;
  }
}
