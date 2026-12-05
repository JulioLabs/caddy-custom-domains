package com.example.domains.dns;

import java.net.IDN;
import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Turns whatever a customer or Caddy sends into a clean, lower-case hostname, or nothing. */
public final class Hostnames {

  private static final Pattern LABEL = Pattern.compile("[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?");
  private static final int MAX_LENGTH = 253;

  private Hostnames() {}

  /**
   * Accepts {@code shop.example.com}, {@code https://Shop.Example.com/path}, {@code shop.example.com:443} or an internationalised name,
   * and returns {@code shop.example.com} (punycode for IDNs). Empty for anything that isn't a hostname with at least two labels.
   */
  public static Optional<String> normalize(String input) {
    if (input == null || input.isBlank()) {
      return Optional.empty();
    }
    String value = input.trim();
    try {
      if (value.contains("://")) {
        value = URI.create(value).getHost();
      } else {
        value = value.split("[/?#]", 2)[0].replaceFirst(":\\d+$", "");
      }
      if (value == null) {
        return Optional.empty();
      }
      value = IDN.toASCII(value.endsWith(".") ? value.substring(0, value.length() - 1) : value).toLowerCase(Locale.ROOT);
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
    return isValid(value) ? Optional.of(value) : Optional.empty();
  }

  static boolean isValid(String hostname) {
    if (hostname.length() > MAX_LENGTH) {
      return false;
    }
    String[] labels = hostname.split("\\.", -1);
    if (labels.length < 2) {
      return false;
    }
    for (String label : labels) {
      if (!LABEL.matcher(label).matches()) {
        return false;
      }
    }
    return !labels[labels.length - 1].matches("\\d+"); // not an IP address
  }

  /** Keeps a value safe to log: hostname characters only, bounded length. The certificate check is public, so its input is hostile. */
  public static String forLog(String value) {
    if (value == null) {
      return "null";
    }
    String bounded = value.length() > MAX_LENGTH ? value.substring(0, MAX_LENGTH) : value;
    return bounded.replaceAll("[^A-Za-z0-9.-]", "?");
  }
}
