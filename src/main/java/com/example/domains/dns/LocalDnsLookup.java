package com.example.domains.dns;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** For the local profile: every record "exists", so you can add and verify any domain on your machine without touching real DNS. */
@Component
@Profile("local")
public class LocalDnsLookup implements DnsLookup {

  @Override
  public DnsCheck hasTxt(String name, String expectedValue) {
    return DnsCheck.FOUND;
  }

  @Override
  public DnsCheck hasCname(String hostname, String expectedTarget) {
    return DnsCheck.FOUND;
  }
}
