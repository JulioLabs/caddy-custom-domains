package com.example.domains.domain;

import com.example.domains.DomainProperties;
import com.example.domains.DomainProperties.RecheckMode;
import com.example.domains.dns.DnsLookup;
import com.example.domains.dns.DnsLookup.DnsCheck;
import com.example.domains.dns.Hostnames;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The rules for custom domains, in one place: who may add what, when a domain counts as verified, and which hostnames may get a
 * certificate and be served. The certificate check ({@code /allow-domain}) and the request filter both ask this class, so they can't
 * drift apart.
 */
@Service
public class DomainService {

  private static final Logger log = LoggerFactory.getLogger(DomainService.class);
  private static final SecureRandom RANDOM = new SecureRandom();

  private final DomainStore store;
  private final DnsLookup dns;
  private final DomainProperties properties;
  private final Clock clock;

  public DomainService(DomainStore store, DnsLookup dns, DomainProperties properties, Clock clock) {
    this.store = store;
    this.dns = dns;
    this.properties = properties;
    this.clock = clock;
  }

  /** What the customer adds at their DNS provider. */
  public record DnsInstructions(String txtName, String txtValue, String cnameTarget) {}

  /** The answer to "may Caddy get a certificate for this hostname?", with the reason for the logs. */
  public record Decision(boolean allowed, String reason) {
    static Decision allow(String reason) { return new Decision(true, reason); }
    static Decision deny(String reason) { return new Decision(false, reason); }
  }

  public CustomDomain addDomain(String accountId, String input) {
    String hostname = Hostnames.normalize(input).orElseThrow(() -> new IllegalArgumentException("Not a valid domain name"));
    if (isPlatformHostOrBelow(hostname)) {
      throw new IllegalArgumentException("That domain belongs to this service");
    }
    String token = HexFormat.of().formatHex(RANDOM.generateSeed(16));
    return store.save(new CustomDomain(UUID.randomUUID().toString(), accountId, hostname, token));
  }

  public DnsInstructions instructions(CustomDomain domain) {
    return new DnsInstructions(properties.txtPrefix() + "." + domain.hostname(), domain.txtToken(), properties.cnameTarget());
  }

  /**
   * Checks the TXT record. Several accounts may add the same domain, but only the one whose token is in DNS can verify it, and only if
   * nobody verified it first.
   */
  public boolean verify(String accountId, String domainId) {
    CustomDomain domain = ownedDomain(accountId, domainId);
    if (domain.verified()) {
      return true;
    }
    Optional<CustomDomain> other = store.findVerifiedDomain(domain.hostname());
    if (other.isPresent()) {
      throw new IllegalStateException("This domain is already connected to another account");
    }
    DnsInstructions expected = instructions(domain);
    if (dns.hasTxt(expected.txtName(), expected.txtValue()) != DnsCheck.FOUND) {
      return false;
    }
    domain.markVerified(clock.instant());
    store.save(domain);
    log.info("Domain {} verified for account {}", domain.hostname(), accountId);
    return true;
  }

  /** Puts a site on {@code shop.example.com} (or on the domain itself) once {@code example.com} is verified. */
  public Site addSite(String accountId, String domainId, String input, String title) {
    CustomDomain domain = ownedDomain(accountId, domainId);
    if (!domain.verified()) {
      throw new IllegalStateException("Verify the domain first");
    }
    String hostname = Hostnames.normalize(input).orElseThrow(() -> new IllegalArgumentException("Not a valid hostname"));
    if (!hostname.equals(domain.hostname()) && !hostname.endsWith("." + domain.hostname())) {
      throw new IllegalArgumentException(hostname + " is not under " + domain.hostname());
    }
    if (store.findSite(hostname).isPresent()) {
      throw new IllegalStateException(hostname + " already has a site");
    }
    boolean cnameOk = dns.hasCname(hostname, properties.cnameTarget()) == DnsCheck.FOUND;
    return store.save(new Site(UUID.randomUUID().toString(), domain.id(), hostname, title, cnameOk));
  }

  /**
   * Caddy's on-demand TLS asks this before it requests a certificate for a hostname it has never seen. Anything that isn't ours or a
   * live customer site is refused, otherwise anyone could point junk hostnames at the proxy and burn through the CA's rate limits.
   */
  public Decision certificateDecision(String rawHostname) {
    Optional<String> normalized = Hostnames.normalize(rawHostname);
    if (normalized.isEmpty()) {
      return Decision.deny("invalid hostname");
    }
    String hostname = normalized.get();
    if (properties.isPlatformHost(hostname)) {
      return Decision.allow("platform host");
    }
    Optional<Site> site = store.findSite(hostname);
    if (site.isEmpty()) {
      return Decision.deny("no site on this hostname");
    }
    CustomDomain domain = store.findDomain(site.get().domainId()).orElse(null);
    if (domain == null || !domain.verified()) {
      return Decision.deny("domain not verified");
    }
    if (!domain.serving()) {
      return Decision.deny("domain switched off");
    }
    return Decision.allow("site on verified domain " + domain.hostname());
  }

  /**
   * The site to render for a request's hostname. Same rules as the certificate check: the app never trusts that Caddy already filtered
   * the request (a cached certificate, a direct connection or report-only mode would all get past that).
   */
  public Optional<Site> resolveSite(String hostname) {
    return certificateDecision(hostname).allowed() ? Hostnames.normalize(hostname).flatMap(store::findSite) : Optional.empty();
  }

  public enum RecheckOutcome { STILL_VERIFIED, MISSED, UNVERIFIED, LOOKUP_FAILED }

  /**
   * Re-checks a verified domain's TXT record. A failed lookup changes nothing; a missing record counts a miss, and only
   * {@code missesBeforeUnverify} misses in a row unverify the domain (which stops new certificates and requests at once). Also refreshes
   * each site's CNAME status for the dashboard.
   */
  public RecheckOutcome recheck(CustomDomain domain, RecheckMode mode) {
    DnsInstructions expected = instructions(domain);
    DnsCheck txt = dns.hasTxt(expected.txtName(), expected.txtValue());
    RecheckOutcome outcome = switch (txt) {
      case FOUND -> {
        domain.recordCheck(clock.instant(), 0);
        yield RecheckOutcome.STILL_VERIFIED;
      }
      case LOOKUP_FAILED -> {
        domain.recordCheck(clock.instant(), domain.txtMisses());
        yield RecheckOutcome.LOOKUP_FAILED;
      }
      case NOT_FOUND -> {
        int misses = domain.txtMisses() + 1;
        int limit = properties.recheck().missesBeforeUnverify();
        if (misses < limit) {
          domain.recordCheck(clock.instant(), misses);
          log.warn("TXT record for {} missing ({} of {} before unverifying)", domain.hostname(), misses, limit);
          yield RecheckOutcome.MISSED;
        }
        if (mode == RecheckMode.DRY_RUN) {
          domain.recordCheck(clock.instant(), misses);
          log.warn("Dry run: {} would be unverified, TXT record missing {} times in a row", domain.hostname(), misses);
          yield RecheckOutcome.MISSED;
        }
        domain.markUnverified(clock.instant());
        log.warn("Domain {} unverified: TXT record missing {} times in a row", domain.hostname(), misses);
        yield RecheckOutcome.UNVERIFIED;
      }
    };
    store.save(domain);
    if (txt == DnsCheck.FOUND) {
      for (Site site : store.sitesOf(domain.id())) {
        DnsCheck cname = dns.hasCname(site.hostname(), properties.cnameTarget());
        if (cname != DnsCheck.LOOKUP_FAILED && (cname == DnsCheck.FOUND) != site.cnameOk()) {
          store.save(site.withCnameOk(cname == DnsCheck.FOUND));
        }
      }
    }
    return outcome;
  }

  private CustomDomain ownedDomain(String accountId, String domainId) {
    return store.findDomain(domainId).filter(d -> d.accountId().equals(accountId))
          .orElseThrow(() -> new IllegalArgumentException("Unknown domain"));
  }

  private boolean isPlatformHostOrBelow(String hostname) {
    return properties.platformHosts().stream().map(String::toLowerCase)
          .anyMatch(p -> hostname.equals(p) || hostname.endsWith("." + p) || p.endsWith("." + hostname));
  }
}
