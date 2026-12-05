package com.example.domains.tls;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.domains.DomainProperties.RecheckMode;
import com.example.domains.TestSupport;
import com.example.domains.domain.DomainService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AllowDomainControllerTest {

  private MockMvc mvc(TestSupport t) {
    return MockMvcBuilders.standaloneSetup(new AllowDomainController(t.service, t.properties)).build();
  }

  @Test
  void enforcing_AllowsLiveSitesAndRefusesTheRest() throws Exception {
    TestSupport t = new TestSupport(true, null, RecheckMode.ON);
    t.verifiedSite();
    MockMvc mvc = mvc(t);

    mvc.perform(get("/allow-domain").param("domain", "shop.acme.test")).andExpect(status().isOk()).andExpect(content().string("okay"));
    mvc.perform(get("/allow-domain").param("domain", "app.example.com")).andExpect(status().isOk());
    mvc.perform(get("/allow-domain").param("domain", "junk.attacker.test")).andExpect(status().isForbidden());
    mvc.perform(get("/allow-domain")).andExpect(status().isForbidden());
  }

  @Test
  void reportOnly_AnswersOkButSaysDenied() throws Exception {
    TestSupport t = new TestSupport(false, null, RecheckMode.ON);

    mvc(t).perform(get("/allow-domain").param("domain", "junk.attacker.test"))
          .andExpect(status().isOk())
          .andExpect(content().string("denied"));
  }

  @Test
  void enforcing_FailsClosedWhenTheCheckBreaks() throws Exception {
    TestSupport t = new TestSupport(true, null, RecheckMode.ON);
    DomainService broken = mock(DomainService.class);
    when(broken.certificateDecision(any())).thenThrow(new IllegalStateException("database down"));
    MockMvc mvc = MockMvcBuilders.standaloneSetup(new AllowDomainController(broken, t.properties)).build();

    mvc.perform(get("/allow-domain").param("domain", "shop.acme.test")).andExpect(status().isInternalServerError());
  }
}
