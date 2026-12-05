package com.example.domains.dns;

import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import javax.naming.Context;
import javax.naming.NameNotFoundException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.InitialDirContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Real DNS through the JDK's built-in DNS provider: no extra dependency. */
@Component
@Profile("!local")
public class JndiDnsLookup implements DnsLookup {

  private static final Logger log = LoggerFactory.getLogger(JndiDnsLookup.class);

  @Override
  public DnsCheck hasTxt(String name, String expectedValue) {
    try {
      return records(name, "TXT").stream().map(JndiDnsLookup::unquote).anyMatch(expectedValue::equals) ? DnsCheck.FOUND : DnsCheck.NOT_FOUND;
    } catch (NameNotFoundException e) {
      return DnsCheck.NOT_FOUND;
    } catch (NamingException e) {
      log.warn("TXT lookup of {} failed: {}", name, e.getMessage());
      return DnsCheck.LOOKUP_FAILED;
    }
  }

  @Override
  public DnsCheck hasCname(String hostname, String expectedTarget) {
    String expected = canonical(expectedTarget);
    try {
      return records(hostname, "CNAME").stream().map(JndiDnsLookup::canonical).anyMatch(expected::equals) ? DnsCheck.FOUND : DnsCheck.NOT_FOUND;
    } catch (NameNotFoundException e) {
      return DnsCheck.NOT_FOUND;
    } catch (NamingException e) {
      log.warn("CNAME lookup of {} failed: {}", hostname, e.getMessage());
      return DnsCheck.LOOKUP_FAILED;
    }
  }

  private static List<String> records(String name, String type) throws NamingException {
    Hashtable<String, String> env = new Hashtable<>();
    env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory");
    env.put("com.sun.jndi.dns.timeout.initial", "2000");
    env.put("com.sun.jndi.dns.timeout.retries", "2");
    InitialDirContext context = new InitialDirContext(env);
    try {
      Attribute attribute = context.getAttributes(name, new String[] {type}).get(type);
      List<String> values = new ArrayList<>();
      if (attribute != null) {
        NamingEnumeration<?> all = attribute.getAll();
        while (all.hasMore()) {
          values.add(String.valueOf(all.next()));
        }
      }
      return values;
    } finally {
      context.close();
    }
  }

  private static String unquote(String value) {
    return value.replace("\" \"", "").replace("\"", "");
  }

  private static String canonical(String hostname) {
    String lower = hostname.toLowerCase(Locale.ROOT).trim();
    return lower.endsWith(".") ? lower.substring(0, lower.length() - 1) : lower;
  }
}
