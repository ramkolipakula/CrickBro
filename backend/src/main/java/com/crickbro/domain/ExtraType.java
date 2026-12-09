package com.crickbro.domain;

public enum ExtraType {
    NONE(true),
    WIDE(false),
    NO_BALL(false),
    BYE(true),
    LEG_BYE(true),
    PENALTY(true);

    private final boolean legalDelivery;

    ExtraType(boolean legalDelivery) {
        this.legalDelivery = legalDelivery;
    }

    public boolean isLegalDelivery() {
        return legalDelivery;
    }
}
