package com.businessplatform.identity;

import java.util.UUID;

public record PersonProfile(
        UUID id, String firstNames, String paternalSurname, String maternalSurname, String phone) {}
