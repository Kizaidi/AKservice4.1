package org.ak.service.model;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import org.ak.service.exception.InvalidPromoCodeException;

import java.time.LocalDate;
import java.util.regex.Pattern;

/** Промокод: код, скидка в процентах и дата окончания действия. */
@Getter
@ToString
@EqualsAndHashCode
public class PromoCode {
    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z0-9]+$");

    private final String code;
    private final double discountPercent;
    private final LocalDate expiresAt;

    public PromoCode(String code, double discountPercent, LocalDate expiresAt) {
        if (code == null || !CODE_PATTERN.matcher(code).matches()) {
            throw new InvalidPromoCodeException("Код промокода должен состоять из A-Z и 0-9: " + code);
        }
        if (discountPercent <= 0 || discountPercent > 100) {
            throw new InvalidPromoCodeException("Скидка должна быть в диапазоне (0; 100]: " + discountPercent);
        }
        if (expiresAt == null) {
            throw new InvalidPromoCodeException("Не задана дата окончания промокода " + code);
        }
        this.code = code;
        this.discountPercent = discountPercent;
        this.expiresAt = expiresAt;
    }

    /** Промокод просрочен, если дата окончания раньше сегодняшнего дня. */
    public boolean isExpired() {
        return expiresAt.isBefore(LocalDate.now());
    }
}
