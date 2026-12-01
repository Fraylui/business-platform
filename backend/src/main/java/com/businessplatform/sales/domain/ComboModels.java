package com.businessplatform.sales.domain;

import java.util.List;
import java.util.UUID;

/** A menu or combo: groups to choose from, each with its options. */
public final class ComboModels {

    private ComboModels() {}

    /** Without {@code required}, the group must be chosen. */
    public record ComboGroupRequest(String name, Boolean required, List<UUID> optionIds) {}

    public record ComboRequest(List<ComboGroupRequest> groups) {}

    public record ComboOption(UUID productId, String name) {}

    public record ComboGroup(UUID id, String name, boolean required, List<ComboOption> options) {}

    public record ComboView(UUID productId, List<ComboGroup> groups) {}
}
