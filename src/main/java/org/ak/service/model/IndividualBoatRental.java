package org.ak.service.model;

import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Singular;
import lombok.ToString;

import java.util.List;

/** Аренда физическим лицом (в терминах задания - UserSubscription). */
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
public class IndividualBoatRental extends Boat {

    @Builder
    public IndividualBoatRental(String ownerName, String phone, double basePrice, double balance,
                                @Singular("option") List<Option> options,
                                @Singular("promo") List<PromoCode> promos) {
        super(ownerName, phone, basePrice, balance, options, promos);
    }

    public IndividualBoatRental(String ownerName, String phone, double basePrice, double balance) {
        this(ownerName, phone, basePrice, balance, List.of(), List.of());
    }

    @Override
    public RentalType getRentalType() {
        return RentalType.INDIVIDUAL;
    }

    @Override
    public double calculateBillingPrice() {
        return round2(applyPromos(getBasePrice() + sumOptions()));
    }
}
