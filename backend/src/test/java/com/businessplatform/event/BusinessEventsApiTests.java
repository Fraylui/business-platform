package com.businessplatform.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.event.BusinessEvents.NewEvent;
import com.businessplatform.event.application.EventProcessor;
import com.businessplatform.event.application.port.EventStore;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class BusinessEventsApiTests extends PlatformIntegrationTest {

    @Autowired
    TenancyService tenancy;

    @Autowired
    EventStore store;

    @Autowired
    BusinessEvents events;

    @Autowired
    Clock clock;

    /** Remembers what it saw, and fails on demand, like a webhook whose server is down. */
    static final class Recorder implements EventConsumer {
        final List<BusinessEvent> seen = new ArrayList<>();
        boolean failing;

        @Override
        public String name() {
            return "test-recorder";
        }

        @Override
        public void handle(UUID businessId, BusinessEvent event) {
            if (failing) {
                throw new IllegalStateException("servidor caído");
            }
            seen.add(event);
        }
    }

    @Test
    void aSaleLeavesOneEventThatEachConsumerReadsOnce() throws Exception {
        var owner = registerBusiness();
        sellBread(owner);

        var recorder = new Recorder();
        var processor = new EventProcessor(store, List.of(recorder), clock);
        assertThat(processor.drain(owner.businessId())).isEqualTo(1);
        assertThat(recorder.seen).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo("sale.completed");
            assertThat(event.subjectType()).isEqualTo("sale");
            assertThat(event.payload()).containsEntry("totalCents", 350).containsEntry("method", "CASH");
        });
        assertThat(processor.drain(owner.businessId())).isZero();
    }

    @Test
    void aFailingConsumerWaitsAndTheEventStaysForLater() throws Exception {
        var owner = registerBusiness();
        sellBread(owner);

        var recorder = new Recorder();
        recorder.failing = true;
        var processor = new EventProcessor(store, List.of(recorder), clock);
        assertThat(processor.drain(owner.businessId())).isZero();

        var jdbc = tenancy.open(owner.businessId()).jdbc();
        assertThat(jdbc.queryForObject("SELECT failures FROM event_cursor WHERE consumer = 'test-recorder'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT retry_at > now() FROM event_cursor WHERE consumer = 'test-recorder'", Boolean.class)).isTrue();

        // Still waiting: the server came back, but the retry time has not come.
        recorder.failing = false;
        assertThat(processor.drain(owner.businessId())).isZero();
        jdbc.update("UPDATE event_cursor SET retry_at = now() - interval '1 second' WHERE consumer = 'test-recorder'");
        assertThat(processor.drain(owner.businessId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT failures FROM event_cursor WHERE consumer = 'test-recorder'", Integer.class)).isZero();
    }

    @Test
    void anEventInAChangeThatRollsBackNeverExists() throws Exception {
        var owner = registerBusiness();
        var subject = UUID.randomUUID();
        assertThatThrownBy(() -> store.inTransaction(owner.businessId(), () -> {
            events.publish(owner.businessId(), new NewEvent("sale.completed", "sale", subject, null, null, Map.of()));
            throw new IllegalStateException("la venta falló");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(tenancy.open(owner.businessId()).jdbc().queryForObject(
                "SELECT count(*) FROM business_event WHERE subject_id = ?", Long.class, subject)).isZero();
    }

    @Test
    void eventsStayInsideTheirBusiness() throws Exception {
        var seller = registerBusiness();
        var other = registerBusiness();
        sellBread(seller);

        var recorder = new Recorder();
        assertThat(new EventProcessor(store, List.of(recorder), clock).drain(other.businessId())).isZero();
    }

    @Test
    void aVoidedSaleLeavesItsOwnEventAfterTheSale() throws Exception {
        var owner = registerBusiness();
        var sale = sellBread(owner);
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales/{s}/void", owner.businessId(), sale), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"reason\":\"Error del cajero\"}"))
                .andExpect(status().isCreated());

        var recorder = new Recorder();
        new EventProcessor(store, List.of(recorder), clock).drain(owner.businessId());
        assertThat(recorder.seen).extracting(BusinessEvent::type).containsExactly("sale.completed", "sale.voided");
        assertThat(recorder.seen.get(1).payload()).containsEntry("refundCents", 350);
    }

    @Test
    void stockGoingDownToTheMinimumIsToldOnce() throws Exception {
        var owner = registerBusiness();
        sellBread(owner, 4000);
        var recorder = new Recorder();
        var processor = new EventProcessor(store, List.of(recorder), clock);
        processor.drain(owner.businessId());
        // The stock moves while the sale is being made, so its event comes first.
        assertThat(recorder.seen).extracting(BusinessEvent::type).containsExactly("stock.low", "sale.completed");
        assertThat(recorder.seen.get(0).payload()).containsEntry("stock", 4000).containsEntry("minimum", 4000);
    }

    private String sellBread(Owner owner) throws Exception {
        return sellBread(owner, 0);
    }

    private String sellBread(Owner owner, long minimum) throws Exception {
        var product = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Pan","unit":"UNIT","tracking":"NONE","requiresPrescription":false,"minimumStock":%d,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":350}]}
                                """.formatted(minimum)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var productId = JsonPath.<String>read(product, "$.id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), productId).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        var presentationId = JsonPath.<String>read(detail, "$.presentations[0].id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":5000}".formatted(productId, branch(owner))))
                .andExpect(status().isCreated());
        var sale = mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":350}]}"
                                .formatted(branch(owner), productId, presentationId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(sale, "$.id");
    }
}
