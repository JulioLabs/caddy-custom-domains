package com.example.domains.routing;

import com.example.domains.DomainProperties;
import com.example.domains.dns.Hostnames;
import com.example.domains.domain.DomainService;
import com.example.domains.domain.Site;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Decides, for every request, whether it's for the app itself or for a customer's site.
 * <p>
 * Caddy forwards customer traffic to the app's own hostname (so the app's load balancer and its certificate keep working) and passes the
 * hostname the visitor typed in {@code X-Original-Host}. Requests for platform hosts go on to the normal controllers. Requests for a live
 * customer site are forwarded internally to {@link SiteController} with the {@link Site} attached. Everything else gets a plain 404, never
 * the dashboard.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class HostResolutionFilter extends OncePerRequestFilter {

  public static final String SITE_ATTRIBUTE = "customDomains.site";
  public static final String PATH_ATTRIBUTE = "customDomains.path";
  static final String ORIGINAL_HOST = "X-Original-Host";
  static final String PROXY_SECRET = "X-Proxy-Secret";
  static final String ALLOW_DOMAIN_PATH = "/allow-domain";

  private final DomainService domains;
  private final DomainProperties properties;

  public HostResolutionFilter(DomainService domains, DomainProperties properties) {
    this.domains = domains;
    this.properties = properties;
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
    // Caddy's certificate check must work whatever Host it arrives with (an internal address, a private network name), or every
    // certificate is refused.
    if (request.getRequestURI().equals(ALLOW_DOMAIN_PATH)) {
      chain.doFilter(request, response);
      return;
    }

    String host = effectiveHost(request);

    if (properties.isPlatformHost(host)) {
      if (request.getRequestURI().startsWith(SiteController.PATH)) {
        response.sendError(HttpServletResponse.SC_NOT_FOUND); // the internal render path is reachable only through a forward
        return;
      }
      chain.doFilter(request, response);
      return;
    }

    Optional<Site> site = domains.resolveSite(host);
    if (site.isEmpty()) {
      response.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }
    request.setAttribute(SITE_ATTRIBUTE, site.get());
    request.setAttribute(PATH_ATTRIBUTE, request.getRequestURI());
    request.getRequestDispatcher(SiteController.PATH).forward(request, response);
  }

  /**
   * The hostname the visitor asked for. {@code X-Original-Host} can be sent by anyone who reaches the app directly, so it's only trusted
   * when it comes with the proxy's shared secret (if one is configured). Without a secret, a forged header can at worst show a verified
   * customer's public site under the app's hostname, because {@link DomainService#resolveSite} still applies every rule.
   */
  String effectiveHost(HttpServletRequest request) {
    String original = request.getHeader(ORIGINAL_HOST);
    if (original != null && !original.isBlank() && fromProxy(request)) {
      return Hostnames.normalize(original).orElse("");
    }
    return Hostnames.normalize(request.getServerName()).orElse(request.getServerName());
  }

  private boolean fromProxy(HttpServletRequest request) {
    String secret = properties.proxySecret();
    if (secret == null || secret.isBlank()) {
      return true;
    }
    String sent = request.getHeader(PROXY_SECRET);
    return sent != null && MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8), sent.getBytes(StandardCharsets.UTF_8));
  }
}
