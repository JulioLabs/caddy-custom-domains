package com.example.domains.routing;

import com.example.domains.domain.Site;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

/**
 * Renders a customer's site. Reached only through {@link HostResolutionFilter}'s forward, which attaches the resolved {@link Site} and the
 * path the visitor asked for. Replace the body with your product: a store, a blog, a page builder.
 */
@RestController
public class SiteController {

  public static final String PATH = "/_sites/render";

  @RequestMapping(value = PATH, produces = MediaType.TEXT_HTML_VALUE)
  public String render(HttpServletRequest request) {
    Site site = (Site) request.getAttribute(HostResolutionFilter.SITE_ATTRIBUTE);
    String path = (String) request.getAttribute(HostResolutionFilter.PATH_ATTRIBUTE);
    return """
          <!doctype html>
          <html><head><meta charset="utf-8"><title>%s</title></head>
          <body><h1>%s</h1><p>Served for <b>%s</b>, path <code>%s</code>.</p></body></html>
          """.formatted(HtmlUtils.htmlEscape(site.title()), HtmlUtils.htmlEscape(site.title()), HtmlUtils.htmlEscape(site.hostname()),
          HtmlUtils.htmlEscape(path));
  }
}
