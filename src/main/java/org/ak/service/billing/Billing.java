package org.ak.service.billing;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ak.service.exception.DuplicateSubscriptionException;
import org.ak.service.exception.InsufficientFundsException;
import org.ak.service.exception.InvalidEmailException;
import org.ak.service.exception.InvalidPhoneException;
import org.ak.service.exception.InvalidSubscriptionException;
import org.ak.service.exception.PromoCodeExpiredException;
import org.ak.service.exception.SubscriptionNotFoundException;
import org.ak.service.model.Boat;
import org.ak.service.model.PromoCode;
import org.ak.service.repository.SubscriptionRepository;
import org.ak.service.service.NotificationService;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Сервисный слой. HashMap удалён: данные берутся из SubscriptionRepository,
 * внедрённого через конструктор (Dependency Injection).
 */
@Slf4j
@RequiredArgsConstructor
public class Billing {
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^\\+?[0-9]{10,15}$");

    private final NotificationService notificationService;
    private final SubscriptionRepository repository;

    /** Валидирует клиента и делегирует сохранение репозиторию. Некорректные данные в БД не попадают. */
    public void registerSubscription(String email, Boat boat) throws DuplicateSubscriptionException {
        if (boat == null) {
            throw new InvalidSubscriptionException("Аренда не задана");
        }
        if (email == null || !EMAIL_PATTERN.matcher(email).matches()) {
            throw new InvalidEmailException("Некорректный email: " + email);
        }
        if (boat.getPhone() == null || !PHONE_PATTERN.matcher(boat.getPhone()).matches()) {
            throw new InvalidPhoneException("Некорректный телефон: " + boat.getPhone());
        }
        if (repository.existsByEmail(email)) {
            throw new DuplicateSubscriptionException("Клиент с email " + email + " уже зарегистрирован");
        }
        repository.save(email, boat);
    }

    public boolean removeSubscription(String email) {
        return repository.deleteByEmail(email);
    }

    /** Оплата: поиск в БД, проверка промокодов, списание, сохранение баланса, уведомление. */
    public void processPaymentByEmail(String email)
            throws SubscriptionNotFoundException, PromoCodeExpiredException, InsufficientFundsException {
        Boat boat = repository.findByEmail(email).orElseThrow(() ->
                new SubscriptionNotFoundException("Клиент с email " + email + " не найден в базе данных"));

        Optional<PromoCode> expired = boat.getAppliedPromos().stream()
                .filter(PromoCode::isExpired)
                .findFirst();
        if (expired.isPresent()) {
            throw new PromoCodeExpiredException("Промокод " + expired.get().getCode()
                    + " истёк " + expired.get().getExpiresAt() + ", оплата отклонена");
        }

        double price = boat.calculateBillingPrice();
        boat.withdraw(price);
        repository.updateBalance(email, boat.getBalance());

        notificationService.sendNotification(String.format(Locale.US,
                "Оплата принята: %s, списано %.2f руб., остаток %.2f руб.",
                boat.getClass().getSimpleName(), price, boat.getBalance()), email);
    }

    /** Массовая оплата всех клиентов из БД; без циклов - через partitioningBy. */
    public PaymentSummary processAllPayments() {
        Map<Boolean, Long> result = repository.findAllEmails().stream()
                .collect(Collectors.partitioningBy(this::tryPay, Collectors.counting()));
        return new PaymentSummary(result.get(true), result.get(false));
    }

    private boolean tryPay(String email) {
        try {
            processPaymentByEmail(email);
            return true;
        } catch (SubscriptionNotFoundException | PromoCodeExpiredException | InsufficientFundsException e) {
            log.warn("Оплата для {} отклонена: {}", email, e.getMessage());
            return false;
        }
    }

    // ---------- аналитика Stream API: данные из repository.findAll() ----------

    public List<Boat> findVipClients(double minPrice) {
        return repository.findAll().stream()
                .filter(b -> b.calculateBillingPrice() > minPrice)
                .toList();
    }

    public double calculateTotalRevenue() {
        double total = repository.findAll().stream()
                .mapToDouble(Boat::calculateBillingPrice)
                .sum();
        return Math.round(total * 100.0) / 100.0;
    }

    public long countByRentalType(Class<? extends Boat> rentalClass) {
        return repository.findAll().stream()
                .filter(rentalClass::isInstance)
                .count();
    }

    public Map<String, Long> groupCountByRentalType() {
        return repository.findAll().stream()
                .collect(Collectors.groupingBy(b -> b.getClass().getSimpleName(),
                        TreeMap::new, Collectors.counting()));
    }

    public Map<String, Double> revenueByRentalType() {
        return repository.findAll().stream()
                .collect(Collectors.groupingBy(b -> b.getClass().getSimpleName(),
                        TreeMap::new, Collectors.summingDouble(Boat::calculateBillingPrice)));
    }

    public long getTotalCount() {
        return repository.count();
    }
}
