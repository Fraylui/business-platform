package com.businessplatform.einvoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Function;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Settings → Electronic invoicing: who may see and change what, and every wrong setting explained. */
class EInvoiceSetupApiTests extends EInvoiceTestSupport {

    @Test
    void theRegimeIsInternalControlButIssuingNeedsTheExtra() throws Exception {
        var owner = registerBusiness();
        var branch = branch(owner);
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/profile", owner.businessId()), owner.session())
                        .content(profile("NRUS", "10467793549")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extraEnabled").value(false))
                .andExpect(jsonPath("$.profile.regime").value("NRUS"))
                .andExpect(jsonPath("$.ready").value(false));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", owner.businessId()), owner.session())
                        .content(certificate("prueba123")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EXTRA_REQUIRED"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{branch}/einvoice/availability", owner.businessId(), branch).cookie(owner.session()))
                .andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/profile", owner.businessId()), owner.session())
                        .content(profile("GENERAL", "20100070971")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_RUC"));
    }


    @Test
    void everyWrongSettingIsExplainedAndNothingIsSaved() throws Exception {
        var owner = registerBusiness();
        var id = owner.businessId();
        var url = "/api/v1/businesses/{id}/einvoice/profile";
        var post = (Function<String, MockHttpServletRequestBuilder>) path ->
                signed(MockMvcRequestBuilders.post(path, id), owner.session());
        mvc.perform(signed(put(url, id), owner.session()).content(profile("NONE", "20100070970")))
                .andExpect(jsonPath("$.code").value("REGIME_REQUIRED"));
        mvc.perform(signed(put(url, id), owner.session()).content(profile("RER", "20100070970").replace("050101", "05010A")))
                .andExpect(jsonPath("$.code").value("INVALID_UBIGEO"));
        mvc.perform(signed(put(url, id), owner.session()).content(profile("RER", "20100070970").replace("\"RECEIPT\"", "\"FAX\"")))
                .andExpect(jsonPath("$.code").value("INVALID_DEFAULT_DOCUMENT"));
        mvc.perform(signed(put(url, id), owner.session()).content("{\"regime\":\"NONE\",\"defaultDocument\":\"RECEIPT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.defaultDocument").value("TICKET"));
        mvc.perform(post.apply("/api/v1/businesses/{id}/einvoice/test")).andExpect(jsonPath("$.code").value("EXTRA_REQUIRED"));
        mvc.perform(post.apply("/api/v1/businesses/{id}/einvoice/go-live")).andExpect(jsonPath("$.code").value("EXTRA_REQUIRED"));
        enableExtra(owner);
        mvc.perform(post.apply("/api/v1/businesses/{id}/einvoice/test")).andExpect(jsonPath("$.code").value("SETUP_INCOMPLETE"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", id), owner.session())
                        .content("{\"fileBase64\":\"no es base64!!\",\"password\":\"x\",\"proof\":{\"password\":\"%s\"}}".formatted(PASSWORD)))
                .andExpect(jsonPath("$.code").value("CERTIFICATE_UNUSABLE"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", id), owner.session())
                        .content("{\"fileBase64\":\"AAAA\",\"password\":\"x\",\"proof\":{\"password\":\"%s\"}}".formatted(PASSWORD)))
                .andExpect(jsonPath("$.code").value("CERTIFICATE_UNUSABLE"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/sol", id), owner.session())
                        .content("{\"user\":\"a-b\",\"password\":\"clave\",\"proof\":{\"password\":\"%s\"}}".formatted(PASSWORD)))
                .andExpect(jsonPath("$.code").value("INVALID_SOL_USER"));
        mvc.perform(post.apply("/api/v1/businesses/{id}/einvoice/go-live")).andExpect(jsonPath("$.code").value("TEST_REQUIRED"));
        store.markTested(id);
        mvc.perform(post.apply("/api/v1/businesses/{id}/einvoice/go-live")).andExpect(jsonPath("$.code").value("SOL_REQUIRED"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{branch}/einvoice/availability", id, branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.blockedReason").exists());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{branch}/einvoice/receipts", id, branch(owner)).param("day", "2026-01-01").cookie(owner.session()))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/tax", id, UUID.randomUUID()).cookie(owner.session()))
                .andExpect(status().isNotFound());
    }


    @Test
    void theSunatTestIsAnsweredInPlainWordsAndCannotBeRepeatedAtOnce() throws Exception {
        var owner = readyBusiness("GENERAL");
        var test = "/api/v1/businesses/{id}/einvoice/test";
        // Tests never reach SUNAT: the closed local port answers like an absent tax office.
        mvc.perform(signed(MockMvcRequestBuilders.post(test, owner.businessId()), owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passed").value(false))
                .andExpect(jsonPath("$.message").value(Matchers.containsString("No pudimos comunicarnos")));
        mvc.perform(signed(MockMvcRequestBuilders.post(test, owner.businessId()), owner.session()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TEST_TOO_SOON"));
        var product = serviceLine(owner, "Lavado", 1_000);
        var productId = JsonPath.<String>read(product, "$.productId");
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/tax", owner.businessId(), productId), owner.session())
                        .content("{\"treatment\":\"TAXED\",\"rateBasisPoints\":0}"))
                .andExpect(jsonPath("$.code").value("INVALID_TAX_RATE"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/tax", owner.businessId(), productId), owner.session())
                        .content("{\"treatment\":\"UNAFFECTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invoicing").value(true));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/tax", owner.businessId(), productId).cookie(owner.session()))
                .andExpect(jsonPath("$.treatment").value("UNAFFECTED"));
        sale(owner, product, "{\"kind\":\"RECEIPT\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.unaffectedCents").value(1_000))
                .andExpect(jsonPath("$.receipt.taxCents").value(0));
        sale(owner, product, "{\"kind\":\"CREDIT_NOTE\"}").andExpect(jsonPath("$.code").value("INVALID_RECEIPT_KIND"));
        sale(owner, product, "{\"kind\":\"RECEIPT\",\"buyer\":{\"documentType\":\"PASSPORT\",\"documentNumber\":\"AB123456\",\"name\":\"John  Smith\"}}")
                .andExpect(jsonPath("$.receipt.buyer.name").value("John Smith"));
    }


    @Test
    void secretsChangeOnlyAfterThePersonConfirmsWhoTheyAre() throws Exception {
        var owner = registerBusiness();
        enableExtra(owner);
        try (var in = EInvoiceTestSupport.class.getResourceAsStream("/einvoice/test-certificate.p12")) {
            var file = Base64.getEncoder().encodeToString(in.readAllBytes());
            mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", owner.businessId()), owner.session())
                            .content("{\"fileBase64\":\"%s\",\"password\":\"prueba123\",\"proof\":{\"password\":\"no es mi clave\"}}".formatted(file)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
            mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", owner.businessId()), owner.session())
                            .content("{\"fileBase64\":\"%s\",\"password\":\"prueba123\"}".formatted(file)))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/sol", owner.businessId()), owner.session())
                        .content("{\"user\":\"factura1\",\"password\":\"clave-sol\",\"proof\":{\"password\":\"no es mi clave\"}}"))
                .andExpect(status().isUnauthorized());
        assertThat(store.credential(owner.businessId()).hasCertificate()).isFalse();
        assertThat(store.credential(owner.businessId()).hasSol()).isFalse();
    }


    @Test
    void aWrongCertificatePasswordIsExplained() throws Exception {
        var owner = registerBusiness();
        enableExtra(owner);
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", owner.businessId()), owner.session())
                        .content(certificate("otra")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CERTIFICATE_UNUSABLE"));
    }
}
