package com.example.domains.dns;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class HostnamesTest {

  @ParameterizedTest
  @CsvSource({
        "shop.example.com, shop.example.com",
        "Shop.Example.COM, shop.example.com",
        "https://shop.example.com/path?x=1, shop.example.com",
        "shop.example.com:443, shop.example.com",
        "shop.example.com., shop.example.com",
        "bücher.example, xn--bcher-kva.example",
  })
  void normalize_AcceptsCommonForms(String input, String expected) {
    assertThat(Hostnames.normalize(input)).contains(expected);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "localhost", "10.0.0.1", "-bad.example.com", "bad-.example.com", "a..example.com", "sp ace.example.com",
        "under_score.example.com"})
  void normalize_RejectsWhatIsNotAHostname(String input) {
    assertThat(Hostnames.normalize(input)).isEmpty();
  }

  @Test
  void forLog_StripsControlCharactersAndBoundsLength() {
    assertThat(Hostnames.forLog("evil.com\nFAKE LOG LINE")).isEqualTo("evil.com?FAKE?LOG?LINE");
    assertThat(Hostnames.forLog("x".repeat(400))).hasSize(253);
  }
}
