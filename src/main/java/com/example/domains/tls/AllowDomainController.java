package com.example.domains.tls;

import com.example.domains.DomainProperties;
import com.example.domains.dns.Hostnames;
import com.example.domains.domain.DomainService;
import com.example.domains.domain.DomainService.Decision;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The {@code ask} endpoint of Caddy's on-demand TLS: {@code GET /allow-domain?domain=shop.example.com}.
 * <p>
 * Caddy reads only the status code. Any 2xx lets it request a certificate; anything else (including a timeout) cancels issuance. The
 * body is for humans.
 * <ul>
 *   <li>200 {@code okay}: allowed</li>
 *   <li>403 {@code denied}: not ours, not verified or switched off</li>
 *   <li>500 {@code error}: the check itself failed; issuance is refused anyway (fail closed)</li>
 * </ul>
 * With {@code domains.enforce=false} (report-only) refusals still return 200, logged as {@code ALLOW_DOMAIN would-deny}. Ship it that way
 * first, read the log for a few days to make sure no real customer hostname shows up, then turn enforcement on.
 */
@RestController
public class AllowDomainController {

  private static final Logger log = LoggerFactory.getLogger(AllowDomainController.class);

  private final DomainService domains;
  private final boolean enforce;

  public AllowDomainController(DomainService domains, DomainProperties properties) {
    this.domains = domains;
    this.enforce = properties.enforce();
    if (!enforce) {
      log.warn("/allow-domain is REPORT-ONLY (domains.enforce=false): refused hostnames still get 200, so Caddy issues certificates for them");
    }
  }

  @GetMapping("/allow-domain")
  public ResponseEntity<String> allow(@RequestParam(value = "domain", required = false) String domain) {
    Decision decision;
    try {
      decision = domains.certificateDecision(domain);
    } catch (RuntimeException e) {
      log.error("ALLOW_DOMAIN check failed for {}", Hostnames.forLog(domain), e);
      return enforce ? ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("error") : ResponseEntity.ok("error");
    }
    if (decision.allowed()) {
      log.debug("ALLOW_DOMAIN allowed hostname={} reason={}", Hostnames.forLog(domain), decision.reason());
      return ResponseEntity.ok("okay");
    }
    if (!enforce) {
      log.warn("ALLOW_DOMAIN would-deny hostname={} reason={}", Hostnames.forLog(domain), decision.reason());
      return ResponseEntity.ok("denied");
    }
    log.info("ALLOW_DOMAIN denied hostname={} reason={}", Hostnames.forLog(domain), decision.reason());
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body("denied");
  }
}
