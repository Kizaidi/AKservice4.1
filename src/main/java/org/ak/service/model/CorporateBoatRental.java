package org.ak.service.model;

import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Singular;
import lombok.ToString;
import org.ak.service.exception.InvalidSubscriptionException;

import java.util.List;

/** Корпоративная аренда со скидкой corporateDiscount (в терминах задания - CorporateSubscription). */
@Getter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
public class CorporateBoatRental extends Boat {
    /** Доля от 0 (включительно) до 1 (не включительно): 0.25 = скидка 25 %. */
    private final double corporateDiscount;

    @Builder
    public CorporateBoatRental(String ownerName, String phone, double basePrice, double balance,
                               double corporateDiscount,
                               @Singular("option") List<Option> options,
                               @Singular("promo") List<PromoCode> promos) {
        super(ownerName, phone, basePrice, balance, options, promos);
        if (corporateDiscount < 0 || corporateDiscount >= 1) {
            throw new InvalidSubscriptionException(
                    "Корпоративная скидка должна быть в диапазоне [0; 1): " + corporateDiscount);
        }
        this.corporateDiscount = corporateDiscount;
    }

    public CorporateBoatRental(String ownerName, String phone, double basePrice, double balance,
                               double corporateDiscount) {
        this(ownerName, phone, basePrice, balance, corporateDiscount, List.of(), List.of());
    }

    @Override
    public RentalType getRentalType() {
        return RentalType.CORPORATE;
    }

    @Override
    public double calculateBillingPrice() {
        return round2(applyPromos(getBasePrice() + sumOptions()) * (1.0 - corporateDiscount));
    }
}
