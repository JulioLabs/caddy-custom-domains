package com.example.domains.web;

import com.example.domains.domain.CustomDomain;
import com.example.domains.domain.DomainService;
import com.example.domains.domain.DomainService.DnsInstructions;
import com.example.domains.domain.DomainStore;
import com.example.domains.domain.Site;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The dashboard side: add a domain, see the DNS records to create, verify, add sites. The account comes from an {@code X-Account-Id}
 * header to keep the example small; use your real authentication here.
 */
@RestController
@RequestMapping("/api/domains")
public class DomainController {

  private final DomainService domains;
  private final DomainStore store;

  public DomainController(DomainService domains, DomainStore store) {
    this.domains = domains;
    this.store = store;
  }

  public record AddDomain(@NotBlank String hostname) {}

  public record AddSite(@NotBlank String hostname, @NotBlank String title) {}

  public record DomainView(String id, String hostname, boolean verified, boolean serving, DnsInstructions dns, List<Site> sites) {}

  @GetMapping
  public List<DomainView> list(@RequestHeader(value = "X-Account-Id", defaultValue = "demo") String account) {
    return store.domainsOf(account).stream().map(this::view).toList();
  }

  @PostMapping
  public DomainView add(@RequestHeader(value = "X-Account-Id", defaultValue = "demo") String account, @RequestBody AddDomain body) {
    return view(domains.addDomain(account, body.hostname()));
  }

  @PostMapping("/{id}/verify")
  public ResponseEntity<DomainView> verify(@RequestHeader(value = "X-Account-Id", defaultValue = "demo") String account,
                                           @PathVariable String id) {
    boolean verified = domains.verify(account, id);
    DomainView view = view(store.findDomain(id).orElseThrow());
    return verified ? ResponseEntity.ok(view) : ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(view);
  }

  @PostMapping("/{id}/sites")
  public Site addSite(@RequestHeader(value = "X-Account-Id", defaultValue = "demo") String account, @PathVariable String id,
                      @RequestBody AddSite body) {
    return domains.addSite(account, id, body.hostname(), body.title());
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
    return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
  }

  @ExceptionHandler(IllegalStateException.class)
  public ResponseEntity<Map<String, String>> conflict(IllegalStateException e) {
    return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
  }

  private DomainView view(CustomDomain d) {
    return new DomainView(d.id(), d.hostname(), d.verified(), d.serving(), domains.instructions(d), store.sitesOf(d.id()));
  }
}
