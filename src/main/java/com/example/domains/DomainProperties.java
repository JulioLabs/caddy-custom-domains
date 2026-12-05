package com.example.domains;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code domains.*} in application.yml.
 *
 * @param platformHosts   hostnames that belong to the app itself (dashboard, marketing site). They always get a certificate and are never
 *                        looked up as customer domains.
 * @param cnameTarget     the hostname customers point their CNAME at: the Caddy server, e.g. {@code proxy.example.com}
 * @param txtPrefix       label in front of the customer's hostname for the ownership TXT record, e.g. {@code _domain-verify}
 * @param enforce         false: the certificate check only logs what it would refuse (report-only rollout). true: it refuses.
 * @param proxySecret     optional shared secret Caddy sends in {@code X-Proxy-Secret}. When set, {@code X-Original-Host} is trusted only
 *                        on requests that carry it. Leave empty only if every customer page is public anyway.
 * @param recheck         the scheduled re-check of verified domains
 */
@ConfigurationProperties(prefix = "domains")
public record DomainProperties(List<String> platformHosts, String cnameTarget, String txtPrefix, boolean enforce, String proxySecret,
                               Recheck recheck) {

  public enum RecheckMode {
    /** Doesn't run. */
    OFF,
    /** Checks and logs, never unverifies. */
    DRY_RUN,
    /** Unverifies a domain once its TXT record has been missing {@code missesBeforeUnverify} checks in a row. */
    ON
  }

  /**
   * @param mode                 what the job may do
   * @param intervalMinutes      how often each verified domain is checked
   * @param missesBeforeUnverify checks in a row that must miss the TXT record before the domain is unverified
   * @param batchSize            most domains checked per run, so a slow DNS server can't make one run overrun
   */
  public record Recheck(RecheckMode mode, int intervalMinutes, int missesBeforeUnverify, int batchSize) {}

  public boolean isPlatformHost(String hostname) {
    return platformHosts.stream().anyMatch(h -> h.equalsIgnoreCase(hostname));
  }
}
