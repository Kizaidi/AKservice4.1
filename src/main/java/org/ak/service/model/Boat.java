package org.ak.service.model;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.ak.service.exception.InsufficientFundsException;
import org.ak.service.exception.InvalidSubscriptionException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Абстрактная аренда лодки / каяка (в терминах задания - Subscription).
 * Не зависит от JDBC: о БД знает только пакет repository.
 */
@Getter
@ToString
@EqualsAndHashCode
public abstract class Boat {
    private final String ownerName;
    private final String phone;
    private final double basePrice;

    @Setter(AccessLevel.PROTECTED)
    private double balance;

    @Getter(AccessLevel.NONE)
    private final List<Option> appliedOptions = new ArrayList<>();
    @Getter(AccessLevel.NONE)
    private final List<PromoCode> appliedPromos = new ArrayList<>();

    protected Boat(String ownerName, String phone, double basePrice, double balance,
                   List<Option> options, List<PromoCode> promos) {
        if (ownerName == null || ownerName.isBlank()) {
            throw new InvalidSubscriptionException("Имя владельца аренды не задано");
        }
        if (basePrice <= 0) {
            throw new InvalidSubscriptionException("Базовая стоимость должна быть больше 0: " + basePrice);
        }
        if (balance < 0) {
            throw new InvalidSubscriptionException("Баланс не может быть отрицательным: " + balance);
        }
        this.ownerName = ownerName;
        this.phone = phone;
        this.basePrice = basePrice;
        this.balance = balance;
        if (options != null) {
            options.forEach(this::addOption);
        }
        if (promos != null) {
            promos.forEach(this::addPromo);
        }
    }

    public void addOption(Option option) {
        if (option == null) {
            throw new IllegalArgumentException("Опция не может быть null");
        }
        appliedOptions.add(option);
    }

    public void addPromo(PromoCode promo) {
        if (promo == null) {
            throw new IllegalArgumentException("Промокод не может быть null");
        }
        appliedPromos.add(promo);
    }

    public List<Option> getAppliedOptions() {
        return Collections.unmodifiableList(appliedOptions);
    }

    public List<PromoCode> getAppliedPromos() {
        return Collections.unmodifiableList(appliedPromos);
    }

    /** Списание со счёта клиента. */
    public void withdraw(double amount) throws InsufficientFundsException {
        if (amount > balance) {
            throw new InsufficientFundsException(String.format(Locale.US,
                    "Недостаточно средств: баланс %.2f, требуется %.2f", balance, amount));
        }
        setBalance(Math.round((balance - amount) * 100.0) / 100.0);
    }

    protected double sumOptions() {
        return appliedOptions.stream().mapToDouble(Option::getPrice).sum();
    }

    /** Применяет все непросроченные промокоды: умножение на (1 - d / 100). */
    protected double applyPromos(double price) {
        double factor = appliedPromos.stream()
                .filter(p -> !p.isExpired())
                .map(p -> 1.0 - p.getDiscountPercent() / 100.0)
                .reduce(1.0, (a, b) -> a * b);
        return price * factor;
    }

    protected static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public abstract RentalType getRentalType();

    public abstract double calculateBillingPrice();
}
