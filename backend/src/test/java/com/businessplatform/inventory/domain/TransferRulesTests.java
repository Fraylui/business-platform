package com.businessplatform.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import com.businessplatform.inventory.domain.TransferModels.TransferStatus;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TransferRulesTests {

    private static void rejected(Runnable rule, String code) {
        assertThatThrownBy(rule::run).isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(code));
    }

    @Test
    void codeHasSixDigits() {
        assertThat(TransferRules.code(1)).isEqualTo("T-000001");
    }

    @Test
    void sameBranchRejected() {
        var branch = UUID.randomUUID();
        rejected(() -> TransferRules.validateRoute(branch, branch), "TRANSFER_SAME_BRANCH");
        assertThatNoException().isThrownBy(() -> TransferRules.validateRoute(branch, UUID.randomUUID()));
    }

    @Test
    void receivingMoreThanSentRejected() {
        rejected(() -> TransferRules.validateReceived(10_000, 11_000, null), "RECEIVED_TOO_MUCH");
        rejected(() -> TransferRules.validateReceived(10_000, -1, "x"), "RECEIVED_TOO_MUCH");
    }

    @Test
    void shortWithoutReasonRejected() {
        rejected(() -> TransferRules.validateReceived(10_000, 9_000, null), "REASON_REQUIRED");
        rejected(() -> TransferRules.validateReceived(10_000, 9_000, "  "), "REASON_REQUIRED");
        rejected(() -> TransferRules.validateReceived(10_000, 9_000, "x".repeat(121)), "REASON_REQUIRED");
    }

    @Test
    void shortWithReasonPasses() {
        assertThatNoException().isThrownBy(() -> TransferRules.validateReceived(10_000, 9_000, "Se rompió"));
        assertThatNoException().isThrownBy(() -> TransferRules.validateReceived(10_000, 10_000, null));
    }

    @Test
    void allReceivedIsReceived() {
        assertThat(TransferRules.statusAfter(List.of(new long[] {10_000, 10_000}, new long[] {1_000, 1_000}))).isEqualTo(TransferStatus.RECEIVED);
    }

    @Test
    void anyShortIsReceivedShort() {
        assertThat(TransferRules.statusAfter(List.of(new long[] {10_000, 10_000}, new long[] {1_000, 0}))).isEqualTo(TransferStatus.RECEIVED_SHORT);
    }
}
