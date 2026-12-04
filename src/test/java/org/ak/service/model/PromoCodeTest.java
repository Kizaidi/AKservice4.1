package org.ak.service.model;

import org.ak.service.exception.InvalidPromoCodeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PromoCodeTest {

    @Test
    @DisplayName("isExpired(): вчера - просрочен, сегодня - действует")
    void shouldDetectExpiration() {
        assertTrue(new PromoCode("OLD", 10.0, LocalDate.now().minusDays(1)).isExpired());
        assertFalse(new PromoCode("NEW", 10.0, LocalDate.now()).isExpired());
    }

    @Test
    @DisplayName("Некорректный код или скидка -> InvalidPromoCodeException")
    void shouldValidate() {
        LocalDate date = LocalDate.now().plusDays(1);
        assertThrows(InvalidPromoCodeException.class, () -> new PromoCode("bad code!", 10.0, date));
        assertThrows(InvalidPromoCodeException.class, () -> new PromoCode("OK", 110.0, date));
        assertThrows(InvalidPromoCodeException.class, () -> new PromoCode("OK", 10.0, null));
    }

    @Test
    @DisplayName("Просроченный промокод не влияет на цену")
    void expiredPromoDoesNotAffectPrice() {
        Boat boat = IndividualBoatRental.builder().ownerName("A").phone("+79990000000")
                .basePrice(1000.0).balance(0.0)
                .promo(new PromoCode("OLD", 50.0, LocalDate.now().minusDays(1))).build();
        assertEquals(1000.0, boat.calculateBillingPrice(), 0.001);
    }
}
