package com.businessplatform.customer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import com.businessplatform.customer.domain.CustomerModels.CustomerDraft;
import com.businessplatform.customer.domain.CustomerModels.CustomerKind;
import com.businessplatform.customer.domain.CustomerModels.CustomerName;
import com.businessplatform.customer.domain.CustomerModels.DocumentType;
import org.junit.jupiter.api.Test;

class CustomerRulesTests {

    private static CustomerDraft person(String firstNames, String phone, DocumentType type, String number) {
        return new CustomerDraft(CustomerKind.PERSON, CustomerName.person(firstNames, null, null), phone, type, number, null, null);
    }

    @Test
    void aPersonNeedsOnlyFirstNames() {
        var clean = CustomerRules.validated(new CustomerDraft(
                null, CustomerName.person("  Rosa   Elena ", " ", null), " ", null, " ", "  ", null));

        assertThat(clean.kind()).isEqualTo(CustomerKind.PERSON);
        assertThat(clean.name().firstNames()).isEqualTo("Rosa Elena");
        assertThat(clean.name().paternalSurname()).isNull();
        assertThat(clean.phone()).isNull();
        assertThat(clean.documentNumber()).isNull();
        assertThat(clean.note()).isNull();
        assertThat(clean.name().display()).isEqualTo("Rosa Elena");
    }

    @Test
    void namesAndSurnamesStayApartAndJoinOnlyToShow() {
        var clean = CustomerRules.validated(new CustomerDraft(
                CustomerKind.PERSON, CustomerName.person("Juan", "Pérez", "Huamán"), null, null, null, null, null));

        assertThat(clean.name().paternalSurname()).isEqualTo("Pérez");
        assertThat(clean.name().maternalSurname()).isEqualTo("Huamán");
        assertThat(clean.name().display()).isEqualTo("Juan Pérez Huamán");
    }

    @Test
    void aCompanyNeedsItsLegalName() {
        var clean = CustomerRules.validated(new CustomerDraft(
                CustomerKind.COMPANY, CustomerName.company(" Ferretería El Sol S.A.C. ", "El Sol"), null, DocumentType.RUC, "20123456789", null, null));

        assertThat(clean.name().legalName()).isEqualTo("Ferretería El Sol S.A.C.");
        assertThat(clean.name().display()).isEqualTo("El Sol (Ferretería El Sol S.A.C.)");
        assertThatThrownBy(() -> CustomerRules.validated(new CustomerDraft(
                CustomerKind.COMPANY, CustomerName.company(" ", "El Sol"), null, null, null, null, null)))
                .extracting("code").isEqualTo("INVALID_NAME");
    }

    @Test
    void aPhoneIsAPeruvianMobile() {
        assertThat(CustomerRules.validated(person("Rosa", "987 654 321", null, null)).phone()).isEqualTo("987654321");
        assertThatThrownBy(() -> CustomerRules.validated(person("Rosa", "12345", null, null)))
                .isInstanceOf(DomainException.class)
                .extracting("code").isEqualTo("INVALID_PHONE");
    }

    @Test
    void eachDocumentHasItsShape() {
        assertThat(CustomerRules.validated(person("Rosa", null, DocumentType.DNI, "4567 8912")).documentNumber()).isEqualTo("45678912");
        assertThat(CustomerRules.validated(person("Ana", null, DocumentType.CE, "ab123456")).documentNumber()).isEqualTo("AB123456");
        assertThatThrownBy(() -> CustomerRules.validated(person("Rosa", null, DocumentType.DNI, "123"))).extracting("code").isEqualTo("INVALID_DOCUMENT");
        assertThatThrownBy(() -> CustomerRules.validated(person("Rosa", null, DocumentType.RUC, "30123456789"))).extracting("code").isEqualTo("INVALID_DOCUMENT");
        assertThatThrownBy(() -> CustomerRules.validated(person("Rosa", null, null, "45678912"))).extracting("code").isEqualTo("INVALID_DOCUMENT");
    }

    @Test
    void namesHaveLimits() {
        assertThatThrownBy(() -> CustomerRules.validated(person("  ", null, null, null))).extracting("code").isEqualTo("INVALID_NAME");
        assertThatThrownBy(() -> CustomerRules.validated(person("x".repeat(61), null, null, null))).extracting("code").isEqualTo("INVALID_NAME");
        assertThatThrownBy(() -> CustomerRules.validated(new CustomerDraft(
                CustomerKind.PERSON, CustomerName.person("Rosa", "x".repeat(41), null), null, null, null, null, null)))
                .extracting("code").isEqualTo("INVALID_NAME");
    }
}
