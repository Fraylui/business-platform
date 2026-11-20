package com.businessplatform.setup.domain;

/** The quick-start list of a new business: each step is done when the business really did it. */
public final class SetupModels {

    private SetupModels() {}

    /** What the owner chose on the list itself. */
    public record SetupChoices(boolean worksAlone, boolean cashConfirmed, boolean dismissed) {}

    /** What the business data already shows. {@code cashModeChanged} means some branch left the starting register mode. */
    public record SetupFacts(boolean stockedProduct, boolean sale, boolean cashModeChanged, boolean team) {}

    public record SetupView(boolean products, boolean firstSale, boolean cash, boolean team, boolean worksAlone, boolean dismissed) {

        public static SetupView of(SetupFacts facts, SetupChoices choices) {
            return new SetupView(
                    facts.stockedProduct(),
                    facts.sale(),
                    facts.cashModeChanged() || choices.cashConfirmed(),
                    facts.team() || choices.worksAlone(),
                    choices.worksAlone(),
                    choices.dismissed());
        }
    }

    /** A change from the list; whatever is left out stays as it was. */
    public record SetupChange(Boolean worksAlone, Boolean cashConfirmed, Boolean dismissed) {

        public SetupChoices applyTo(SetupChoices current) {
            return new SetupChoices(
                    worksAlone == null ? current.worksAlone() : worksAlone,
                    cashConfirmed == null ? current.cashConfirmed() : cashConfirmed,
                    dismissed == null ? current.dismissed() : dismissed);
        }
    }
}
