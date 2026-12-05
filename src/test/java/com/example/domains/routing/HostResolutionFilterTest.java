package com.example.domains.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.domains.DomainProperties.RecheckMode;
import com.example.domains.TestSupport;
import com.example.domains.domain.Site;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class HostResolutionFilterTest {

  private static MockHttpServletRequest request(String serverName, String originalHost, String path) {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
    request.setServerName(serverName);
    if (originalHost != null) {
      request.addHeader(HostResolutionFilter.ORIGINAL_HOST, originalHost);
    }
    return request;
  }

  @Test
  void platformHost_GoesToTheNormalControllers() throws Exception {
    TestSupport t = new TestSupport();
    HostResolutionFilter filter = new HostResolutionFilter(t.service, t.properties);
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request("app.example.com", null, "/api/domains"), new MockHttpServletResponse(), chain);

    assertThat(chain.getRequest()).isNotNull();
  }

  @Test
  void customerHost_IsForwardedToTheSiteWithTheResolvedSite() throws Exception {
    TestSupport t = new TestSupport();
    Site site = t.verifiedSite();
    HostResolutionFilter filter = new HostResolutionFilter(t.service, t.properties);
    MockHttpServletRequest request = request("app.example.com", "shop.acme.test", "/products/1");
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request, response, chain);

    assertThat(chain.getRequest()).isNull();
    assertThat(response.getForwardedUrl()).isEqualTo(SiteController.PATH);
    assertThat(request.getAttribute(HostResolutionFilter.SITE_ATTRIBUTE)).isEqualTo(site);
    assertThat(request.getAttribute(HostResolutionFilter.PATH_ATTRIBUTE)).isEqualTo("/products/1");
  }

  @Test
  void unknownHost_Gets404AndNeverTheDashboard() throws Exception {
    TestSupport t = new TestSupport();
    HostResolutionFilter filter = new HostResolutionFilter(t.service, t.properties);
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request("app.example.com", "unknown.test", "/api/domains"), response, chain);

    assertThat(response.getStatus()).isEqualTo(404);
    assertThat(chain.getRequest()).isNull();
  }

  @Test
  void allowDomain_PassesWhateverTheHost() throws Exception {
    TestSupport t = new TestSupport();
    HostResolutionFilter filter = new HostResolutionFilter(t.service, t.properties);
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request("app", null, "/allow-domain"), new MockHttpServletResponse(), chain); // Caddy over a private network

    assertThat(chain.getRequest()).isNotNull();
  }

  @Test
  void renderPath_IsNotReachableDirectly() throws Exception {
    TestSupport t = new TestSupport();
    HostResolutionFilter filter = new HostResolutionFilter(t.service, t.properties);
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request("app.example.com", null, SiteController.PATH), response, new MockFilterChain());

    assertThat(response.getStatus()).isEqualTo(404);
  }

  @Test
  void withProxySecret_OriginalHostIsIgnoredWithoutIt() {
    TestSupport t = new TestSupport(true, "s3cret", RecheckMode.ON);
    HostResolutionFilter filter = new HostResolutionFilter(t.service, t.properties);

    MockHttpServletRequest forged = request("app.example.com", "shop.acme.test", "/");
    assertThat(filter.effectiveHost(forged)).isEqualTo("app.example.com");

    MockHttpServletRequest proxied = request("app.example.com", "shop.acme.test", "/");
    proxied.addHeader(HostResolutionFilter.PROXY_SECRET, "s3cret");
    assertThat(filter.effectiveHost(proxied)).isEqualTo("shop.acme.test");
  }
}
