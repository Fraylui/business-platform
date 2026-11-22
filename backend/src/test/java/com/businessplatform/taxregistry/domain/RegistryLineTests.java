package com.businessplatform.taxregistry.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RegistryLineTests {

    @Test
    void keepsActiveTaxpayersWithTheirAddressInOneLine() {
        var taxpayer = RegistryLine.parse("20100070970|SUPERMERCADOS PERUANOS SOCIEDAD ANONIMA|ACTIVO|HABIDO|150131|CAL.|MORELLI|-|-|181|-|-|P-2|-|-|").orElseThrow();

        assertThat(taxpayer.ruc()).isEqualTo("20100070970");
        assertThat(taxpayer.name()).isEqualTo("SUPERMERCADOS PERUANOS SOCIEDAD ANONIMA");
        assertThat(taxpayer.domicile()).isEqualTo("HABIDO");
        assertThat(taxpayer.ubigeo()).isEqualTo("150131");
        assertThat(taxpayer.address()).isEqualTo("CAL. MORELLI 181 Dpto. P-2");
    }

    @Test
    void readsZonesBlocksAndLots() {
        var taxpayer = RegistryLine.parse("10467793549|PEREZ MAMANI JUAN|ACTIVO|HABIDO|050101|JR.|CALLAO|URB.|LAS FLORES|-|-|5|-|B|-|").orElseThrow();

        assertThat(taxpayer.address()).isEqualTo("JR. CALLAO Lt. 5 Mz. B LAS FLORES URB.");
    }

    @Test
    void leavesOutTheHeaderInactiveTaxpayersAndBrokenLines() {
        assertThat(RegistryLine.parse("RUC|NOMBRE O RAZÓN SOCIAL|ESTADO DEL CONTRIBUYENTE|CONDICIÓN DE DOMICILIO|UBIGEO|")).isEmpty();
        assertThat(RegistryLine.parse("10285604511|AVENDAÑO LIMAQUISPE CIRILO|BAJA DE OFICIO|HABIDO|-|-|-|-|-|-|-|-|-|-|-|")).isEmpty();
        assertThat(RegistryLine.parse("123|X|ACTIVO|HABIDO|-|")).isEmpty();
        assertThat(RegistryLine.parse("10452159428|-|ACTIVO|HABIDO|-|")).isEmpty();
        assertThat(RegistryLine.parse(null)).isEmpty();
    }

    @Test
    void keepsAccentsAndLeavesUnknownPartsEmpty() {
        var taxpayer = RegistryLine.parse("10717046850|CAMARENA YARINGAÑO DAVID JHOSEP|ACTIVO|NO HABIDO|-|-|-|-|-|-|-|-|-|-|-|").orElseThrow();

        assertThat(taxpayer.name()).isEqualTo("CAMARENA YARINGAÑO DAVID JHOSEP");
        assertThat(taxpayer.domicile()).isEqualTo("NO HABIDO");
        assertThat(taxpayer.ubigeo()).isNull();
        assertThat(taxpayer.address()).isNull();
    }
}
