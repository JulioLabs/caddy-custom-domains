package com.example.domains.domain;

/**
 * Something the customer publishes on a hostname under one of their domains: {@code shop.example.com} → a store, a blog, a landing
 * page. Here it only has a title; in a real product it points at whatever you render.
 *
 * @param cnameOk whether the hostname's CNAME points at the proxy. Shown to the customer as "DNS connected"; it doesn't gate anything,
 *                because a request can only reach Caddy for this hostname if DNS already points there.
 */
public record Site(String id, String domainId, String hostname, String title, boolean cnameOk) {

  public Site withCnameOk(boolean ok) {
    return new Site(id, domainId, hostname, title, ok);
  }
}
