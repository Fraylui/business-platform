package com.businessplatform.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;

class ExportApiTests extends PlatformIntegrationTest {

    @Test
    void theOwnerTakesEverythingInOneFile() throws Exception {
        var owner = registerBusiness();
        mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Arroz, Costeño","unit":"KILOGRAM","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Kilo","factor":1000,"priceCents":450}]}
                                """))
                .andExpect(status().isCreated());

        var started = mvc.perform(get("/api/v1/businesses/{id}/export", owner.businessId()).cookie(owner.session()))
                .andExpect(request().asyncStarted())
                .andReturn();
        var response = mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/zip"))
                .andReturn().getResponse();
        assertThat(response.getHeader("Content-Disposition")).startsWith("attachment; filename=\"datos-del-negocio-");

        var files = new HashMap<String, String>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()), StandardCharsets.UTF_8)) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                files.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        assertThat(files).containsKeys("LEEME.txt", "devoluciones.csv", "productos.csv", "stock.csv", "ventas.csv", "clientes.csv", "movimientos-de-stock.csv");
        assertThat(files.get("productos.csv")).contains("Producto,Marca,Línea").contains("\"Arroz, Costeño\"").contains("4.50");
        assertThat(files.get("ventas.csv")).contains("Fecha y hora,Código,Local");

        mvc.perform(get("/api/v1/businesses/{id}/export", owner.businessId()).cookie(worker(owner, "MANAGER"))).andExpect(status().isForbidden());
    }
}
