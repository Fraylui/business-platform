package com.businessplatform.taxregistry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.taxregistry.application.RegistryImport;
import com.businessplatform.taxregistry.application.port.RegistrySource;
import com.businessplatform.taxregistry.application.port.RegistryStore;
import java.io.IOException;
import java.io.StringReader;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RucRegistryApiTests extends PlatformIntegrationTest {

    private static final String FILE = """
            RUC|NOMBRE O RAZÓN SOCIAL|ESTADO DEL CONTRIBUYENTE|CONDICIÓN DE DOMICILIO|UBIGEO|TIPO DE VÍA|NOMBRE DE VÍA|CÓDIGO DE ZONA|TIPO DE ZONA|NÚMERO|INTERIOR|LOTE|DEPARTAMENTO|MANZANA|KILÓMETRO|
            20100070970|SUPERMERCADOS PERUANOS SOCIEDAD ANONIMA|ACTIVO|HABIDO|150131|CAL.|MORELLI|-|-|181|-|-|P-2|-|-|
            10467793549|PEREZ MAMANI JUAN|ACTIVO|HABIDO|050101|JR.|CALLAO|-|-|123|-|-|-|-|-|
            10285604511|AVENDAÑO LIMAQUISPE CIRILO|BAJA DE OFICIO|HABIDO|-|-|-|-|-|-|-|-|-|-|-|
            """;

    @Autowired
    RegistryStore store;

    @Test
    void aRucTypedAtTheCounterIsAnsweredFromSunatsRegistry() throws Exception {
        assertThat(load(FILE, 1)).isEqualTo(2);
        var owner = registerBusiness();

        mvc.perform(get("/api/v1/businesses/{id}/ruc/{ruc}", owner.businessId(), "20100070970").cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("SUPERMERCADOS PERUANOS SOCIEDAD ANONIMA"))
                .andExpect(jsonPath("$.address").value("CAL. MORELLI 181 Dpto. P-2"));
        // A taxpayer struck off is not offered, and neither is a RUC that does not exist.
        mvc.perform(get("/api/v1/businesses/{id}/ruc/{ruc}", owner.businessId(), "10285604511").cookie(owner.session()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RUC_NOT_ACTIVE"));
        mvc.perform(get("/api/v1/businesses/{id}/ruc/{ruc}", owner.businessId(), "abc").cookie(owner.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/ruc/{ruc}", owner.businessId(), "20100070970"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aBrokenOrIncompleteDownloadLeavesThePreviousRegistryLive() {
        assertThat(load(FILE, 1)).isEqualTo(2);

        var failing = new RegistryImport(store, () -> {
            throw new IOException("SUNAT did not answer");
        }, 1);
        assertThat(failing.run()).isZero();
        // A file far smaller than expected is not trusted either.
        assertThat(load(FILE, 1_000)).isZero();

        assertThat(store.find("20100070970")).isPresent();
        assertThat(store.liveTaxpayers()).isEqualTo(2);
    }

    private long load(String text, long minimum) {
        RegistrySource source = () -> new RegistrySource.Download(new StringReader(text), Instant.parse("2026-11-22T09:38:16Z"));
        return new RegistryImport(store, source, minimum).run();
    }
}
