package com.businessplatform.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** A business loads its products from the sheet it filled in Excel: it sees what will happen, then all goes in at once. */
class ProductImportApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String SHEET = """
            Nombre;Marca;Línea;Unidad;Precio;Código de barras;Stock inicial;Costo unitario;Stock mínimo
            Leche Gloria azul;Gloria;Lácteos;und;4,50;7751271000123;24;3,20;6
            Arroz extra;Costeño;Abarrotes;kg;4,20;;50;3,10;10
            Pan francés;;;und;0,30;;;;
            Leche Gloria Azul;GLORIA;;und;4,60;;;;
            """;

    @Test
    void theOwnerSeesWhatEachRowWillDoThenLoadsTheSheetOnce() throws Exception {
        var owner = registerBusiness();
        mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Pan francés","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":30}]}
                                """))
                .andExpect(status().isCreated());

        preview(owner, owner.session(), SHEET)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newCount").value(2))
                .andExpect(jsonPath("$.duplicateCount").value(2))
                .andExpect(jsonPath("$.errorCount").value(0))
                .andExpect(jsonPath("$.rows[2].status").value("DUPLICATE"))
                .andExpect(jsonPath("$.rows[2].message").value("Ya está en tus productos."))
                .andExpect(jsonPath("$.rows[3].message").value("Repetido: ya está en la fila 2."));

        var key = UUID.randomUUID().toString();
        load(owner, key, SHEET).andExpect(status().isCreated()).andExpect(jsonPath("$.created").value(2)).andExpect(jsonPath("$.skipped").value(2));
        load(owner, key, SHEET).andExpect(status().isCreated()).andExpect(jsonPath("$.created").value(2));

        var list = mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).param("search", "arroz").cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Object>>read(list, "$.items")).hasSize(1);
        var rice = JsonPath.<String>read(list, "$.items[0].id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), rice).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Number>read(detail, "$.stock").longValue()).isEqualTo(50_000);
        assertThat(JsonPath.<String>read(detail, "$.unit")).isEqualTo("KILOGRAM");
        assertThat(JsonPath.<String>read(detail, "$.presentations[0].name")).isEqualTo("Kilo");
        assertThat(JsonPath.<Number>read(detail, "$.minimumStock").longValue()).isEqualTo(10_000);

        load(owner, UUID.randomUUID().toString(), SHEET)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NOTHING_TO_IMPORT"));
    }

    @Test
    void aSheetWithErrorsSavesNothing() throws Exception {
        var owner = registerBusiness();
        var sheet = """
                Nombre;Precio;Código de barras
                Galletas;1,50;7750001
                Atún;;
                Fideos;2;7750001
                """;

        preview(owner, owner.session(), sheet)
                .andExpect(jsonPath("$.errorCount").value(2))
                .andExpect(jsonPath("$.rows[1].message").value("Falta el precio de Atún."))
                .andExpect(jsonPath("$.rows[2].message").value("El código de barras ya está en la fila 2."));
        load(owner, UUID.randomUUID().toString(), sheet)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IMPORT_HAS_ERRORS"));

        var list = mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Object>>read(list, "$.items")).isEmpty();
    }

    @Test
    void onlyWhoManagesProductsCanLoadThem() throws Exception {
        var owner = registerBusiness();
        var cashier = worker(owner, "CASHIER");

        preview(owner, cashier, SHEET).andExpect(status().isForbidden());
        mvc.perform(signed(post("/api/v1/businesses/{id}/product-imports", owner.businessId()), cashier)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(JSON.writeValueAsString(Map.of("branchId", branch(owner), "content", SHEET))))
                .andExpect(status().isForbidden());
    }

    @Test
    void whoCannotRecordStockSeesItBeforeImporting() throws Exception {
        var owner = registerBusiness();
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/roles", owner.businessId()), owner.session())
                        .content("{\"name\":\"Catálogo\",\"permissions\":[{\"permission\":\"PRODUCT_MANAGE\",\"scope\":\"ALL\"}],\"limits\":{}}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var cataloguer = workerWithRole(owner, JsonPath.<String>read(created, "$.id"));

        mvc.perform(signed(post("/api/v1/businesses/{id}/product-imports/preview", owner.businessId()), cataloguer)
                        .content(JSON.writeValueAsString(Map.of("branchId", branch(owner), "content", SHEET))))
                .andExpect(jsonPath("$.errorCount").value(2))
                .andExpect(jsonPath("$.rows[0].message").value("Tu rol no puede registrar stock: deja vacío el Stock inicial de esta fila."));
        mvc.perform(signed(post("/api/v1/businesses/{id}/product-imports/preview", owner.businessId()), cataloguer)
                        .content(JSON.writeValueAsString(Map.of("branchId", branch(owner), "content", "Nombre;Precio\nPan;0,30"))))
                .andExpect(jsonPath("$.errorCount").value(0));
    }

    private ResultActions preview(Owner owner, Cookie session, String sheet) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/product-imports/preview", owner.businessId()), session)
                .content(JSON.writeValueAsString(Map.of("content", sheet))));
    }

    private ResultActions load(Owner owner, String key, String sheet) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/product-imports", owner.businessId()), owner.session())
                .header("Idempotency-Key", key)
                .content(JSON.writeValueAsString(Map.of("branchId", branch(owner), "content", sheet))));
    }

    private String branch(Owner owner) throws Exception {
        var branches = mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(branches, "$[0].id");
    }

    private Cookie worker(Owner owner, String template) throws Exception {
        var roles = mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return workerWithRole(owner, JsonPath.<List<String>>read(roles, "$[?(@.templateCode=='%s')].id".formatted(template)).getFirst());
    }

    private Cookie workerWithRole(Owner owner, String roleId) throws Exception {
        var phone = nextPhone();
        var body = """
                {"firstNames":"Luis Alberto","paternalSurname":"Tineo","maternalSurname":"Cárdenas",
                 "phone":"%s","roleId":"%s","branchIds":["%s"]}
                """.formatted(phone, roleId, branch(owner));
        var added = mvc.perform(signed(post("/api/v1/businesses/{id}/staff", owner.businessId()), owner.session()).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var temporary = JsonPath.<String>read(added, "$.temporaryPassword");
        var session = login(phone, temporary);
        mvc.perform(signed(post("/api/v1/auth/password"), session)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(temporary, NEW_PASSWORD)))
                .andExpect(status().isNoContent());
        return session;
    }
}
