package com.businessplatform.taxregistry;

import java.util.Optional;

/** What other modules may ask of the RUC registry. Only active taxpayers are kept, so finding one means it is active. */
public interface RucRegistry {

    /** {@code domicile} is SUNAT's word for whether the tax address was found (HABIDO) or not. */
    record Taxpayer(String ruc, String name, String domicile, String ubigeo, String address) {}

    Optional<Taxpayer> find(String ruc);
}
