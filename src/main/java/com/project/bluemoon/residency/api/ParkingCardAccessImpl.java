package com.project.bluemoon.residency.api;

import com.project.bluemoon.residency.service.ParkingCardService;
import org.springframework.stereotype.Component;

@Component
class ParkingCardAccessImpl implements ParkingCardAccess {
    private final ParkingCardService cards;

    ParkingCardAccessImpl(ParkingCardService cards) {
        this.cards = cards;
    }

    @Override
    public BillingContext lockForAccessChange(long cardId, boolean suspend) {
        return cards.lockForAccessChange(cardId, suspend);
    }

    @Override
    public void changeAccess(long cardId, boolean suspend, String reason) {
        cards.changeAccess(cardId, suspend, reason);
    }
}
