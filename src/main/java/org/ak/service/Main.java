package org.ak.service;

import org.ak.service.billing.Billing;
import org.ak.service.exception.DataAccessException;
import org.ak.service.exception.DuplicateSubscriptionException;
import org.ak.service.exception.InsufficientFundsException;
import org.ak.service.exception.InvalidEmailException;
import org.ak.service.exception.InvalidPhoneException;
import org.ak.service.exception.InvalidPromoCodeException;
import org.ak.service.exception.InvalidSubscriptionException;
import org.ak.service.exception.PromoCodeExpiredException;
import org.ak.service.exception.SubscriptionNotFoundException;
import org.ak.service.model.Boat;
import org.ak.service.model.CorporateBoatRental;
import org.ak.service.model.IndividualBoatRental;
import org.ak.service.model.Option;
import org.ak.service.model.PromoCode;
import org.ak.service.repository.SubscriptionRepository;
import org.ak.service.service.NotificationService;
import org.ak.service.service.impl.EmailNotification;
import org.ak.service.service.impl.SmsNotification;
import org.ak.service.util.UserDataGenerator;
import org.ak.service.util.Console;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Демонстрация персистентности: файловая БД H2 ./data/ak_db.mv.db.
 * (Без @Slf4j намеренно: UTF-8 для System.out задаётся до создания логгеров.)
 */
public class Main {
    private static final String JDBC_URL = "jdbc:h2:./data/ak_db";
    private static final String DB_USER = "sa";
    private static final String DB_PASSWORD = "";
    private static final int USERS_COUNT = 30;
    private static final long SEED = 2026L;
    private static final double VIP_THRESHOLD = 5000.0;

    static {
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
    }

    public static void main(String[] args) {
        SubscriptionRepository repository = new SubscriptionRepository(JDBC_URL, DB_USER, DB_PASSWORD);
        repository.initDatabase();

        NotificationService emailService = new EmailNotification();
        NotificationService smsService = new SmsNotification();
        Billing billing = new Billing(emailService, repository);

        // ===== 1. Первый запуск: генерация. Второй запуск: данные уже в файле БД =====
        if (billing.getTotalCount() == 0) {
            Console.header("ПЕРВЫЙ ЗАПУСК: БД пуста, генерируем клиентов (Datafaker)");
            int created = UserDataGenerator.populate(billing, USERS_COUNT, SEED);
            Console.ok("Сгенерировано и сохранено в БД клиентов: %d", created);
        } else {
            Console.header("ПОВТОРНЫЙ ЗАПУСК: данные загружены из существующего файла БД H2");
            Console.info("Записей в БД: %d (генерация не выполняется)", billing.getTotalCount());
        }

        // ===== 2. Аналитика Stream API, данные из repository.findAll() =====
        printStatistics(billing);

        // ===== 3. Уведомления первым 10 клиентам из БД: e-mail и SMS =====
        Console.header("УВЕДОМЛЕНИЯ ПЕРВЫМ 10 КЛИЕНТАМ ИЗ БД (e-mail + SMS)");
        repository.findAllEmails().stream().limit(10).forEach(email ->
                repository.findByEmail(email).ifPresent(boat -> {
                    String text = String.format(Locale.US, "%s, ваша аренда: %.2f руб.",
                            boat.getOwnerName(), boat.calculateBillingPrice());
                    emailService.sendNotification(text, email);
                    smsService.sendNotification(text, boat.getPhone());
                }));

        // ===== 4. Сценарии исключений (из ЛР 3) + новые для БД =====
        Console.header("СЦЕНАРИИ ИСКЛЮЧЕНИЙ");
        long before = billing.getTotalCount();
        scenarioPayTwoClients(billing, repository);
        scenarioNotFound(billing);
        scenarioInvalidPrice();
        scenarioDuplicate(billing, repository);
        scenarioInvalidPromo();
        scenarioExpiredPromo(billing, repository);
        scenarioInsufficientFunds(billing, repository);
        scenarioInvalidEmailAndPhone(billing);
        scenarioDataAccess();
        Console.blank();
        Console.kv("Клиентов в БД до сценариев", before);
        Console.kv("Клиентов в БД после сценариев", billing.getTotalCount());
        Console.info("Некорректные записи не добавлены");

        // ===== 5. Итог: статистика не изменилась =====
        printStatistics(billing);
    }

    // ------------------------------------------------------------------ статистика

    private static void printStatistics(Billing billing) {
        Console.header("СТАТИСТИКА ИЗ БАЗЫ ДАННЫХ H2");

        Console.kv("Всего клиентов в БД", billing.getTotalCount());
        Console.kv("Общая прогнозируемая выручка",
                String.format(Locale.US, "%.2f руб.", billing.calculateTotalRevenue()));
        Console.kv("Физлиц", billing.countByRentalType(IndividualBoatRental.class));
        Console.kv("Корпоративных", billing.countByRentalType(CorporateBoatRental.class));

        Console.blank();
        Console.section("Группировка по типу аренды");
        billing.groupCountByRentalType().forEach((type, count) ->
                Console.row("%-28s → %d", type, count));

        Console.blank();
        Console.section("Выручка по типу аренды");
        billing.revenueByRentalType().forEach((type, sum) ->
                Console.row("%-28s → %.2f руб.", type, sum));

        List<Boat> vip = billing.findVipClients(VIP_THRESHOLD);
        Console.blank();
        Console.section(String.format("Топ-5 VIP (чек > %.0f руб.) — всего: %d",
                VIP_THRESHOLD, vip.size()));

        Console.row("%-28s %-14s %12s %8s %10s",
                "Клиент", "Тип", "Сумма", "Опций", "Промо");
        Console.separator();
        vip.stream()
                .sorted(Comparator.comparingDouble(Boat::calculateBillingPrice).reversed())
                .limit(5)
                .forEach(b -> Console.row("%-28s %-14s %10.2f %8d %10d",
                        truncate(b.getOwnerName(), 28),
                        b.getRentalType(),
                        b.calculateBillingPrice(),
                        b.getAppliedOptions().size(),
                        b.getAppliedPromos().size()));
    }

    // ------------------------------------------------------------------ сценарии

    private static void scenarioPayTwoClients(Billing billing, SubscriptionRepository repository) {
        Console.section("Сценарий 1: оплата двух клиентов из БД (баланс сохраняется в файле БД)");
        List<String> emails = repository.findAllEmails().stream().limit(2).toList();
        try {
            for (String email : emails) {
                double before = repository.findByEmail(email).orElseThrow().getBalance();
                billing.processPaymentByEmail(email);
                double after = repository.findByEmail(email).orElseThrow().getBalance();
                Console.ok("%-30s баланс %.2f → %.2f", email, before, after);
            }
        } catch (SubscriptionNotFoundException | PromoCodeExpiredException | InsufficientFundsException e) {
            Console.error("Оплата отклонена: %s", e.getMessage());
        } finally {
            Console.info("[finally] обработка оплаты завершена");
        }
    }

    private static void scenarioNotFound(Billing billing) {
        Console.section("Сценарий 2: оплата для fake@mail.com (SubscriptionNotFoundException)");
        try {
            billing.processPaymentByEmail("fake@mail.com");
            Console.warn("Исключение не было брошено (неожиданно)");
        } catch (SubscriptionNotFoundException | PromoCodeExpiredException | InsufficientFundsException e) {
            Console.error("%s: %s", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    private static void scenarioInvalidPrice() {
        Console.section("Сценарий 3: базовая стоимость -100.0 (InvalidSubscriptionException)");
        try {
            new IndividualBoatRental("Анна Смирнова", "+79990000000", -100.0, 1000.0);
            Console.warn("Исключение не было брошено (неожиданно)");
        } catch (InvalidSubscriptionException e) {
            Console.error("%s: %s", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    private static void scenarioDuplicate(Billing billing, SubscriptionRepository repository) {
        Console.section("Сценарий 4: повторная регистрация существующего email (DuplicateSubscriptionException)");
        String email = repository.findAllEmails().get(0);
        try {
            billing.registerSubscription(email,
                    new IndividualBoatRental("Дубликат", "+79990000001", 500.0, 1000.0));
            Console.warn("Исключение не было брошено (неожиданно)");
        } catch (DuplicateSubscriptionException e) {
            Console.error("%s: %s", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    private static void scenarioInvalidPromo() {
        Console.section("Сценарий 5: промокод «bad code!» со скидкой 110 (InvalidPromoCodeException)");
        try {
            new PromoCode("bad code!", 110.0, LocalDate.now().plusDays(10));
            Console.warn("Исключение не было брошено (неожиданно)");
        } catch (InvalidPromoCodeException e) {
            Console.error("%s: %s", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    private static void scenarioExpiredPromo(Billing billing, SubscriptionRepository repository) {
        Console.section("Сценарий 6: промокод OLD2020 со сроком «вчера» (PromoCodeExpiredException)");
        String email = "expired.demo@example.com";
        billing.removeSubscription(email);
        try {
            Boat boat = IndividualBoatRental.builder()
                    .ownerName("Демо Просрочка").phone("+79990000002")
                    .basePrice(1000.0).balance(10_000.0)
                    .promo(new PromoCode("OLD2020", 10.0, LocalDate.now().minusDays(1)))
                    .build();
            billing.registerSubscription(email, boat);
            billing.processPaymentByEmail(email);
        } catch (PromoCodeExpiredException e) {
            Console.error("%s: %s", e.getClass().getSimpleName(), e.getMessage());
            Console.info("Баланс в БД не изменился: %.2f",
                    repository.findByEmail(email).orElseThrow().getBalance());
        } catch (DuplicateSubscriptionException | SubscriptionNotFoundException | InsufficientFundsException e) {
            Console.warn("Неожиданная ошибка: %s", e.getMessage());
        } finally {
            billing.removeSubscription(email);
            Console.info("[finally] временная запись удалена из БД");
        }
    }

    private static void scenarioInsufficientFunds(Billing billing, SubscriptionRepository repository) {
        Console.section("Сценарий 7: баланс 100 руб., опция на 1 000 000 руб. (InsufficientFundsException)");
        String email = "poor.demo@example.com";
        billing.removeSubscription(email);
        try {
            Boat boat = IndividualBoatRental.builder()
                    .ownerName("Демо Бедняк").phone("+79990000003")
                    .basePrice(1000.0).balance(100.0)
                    .option(new Option("Яхта-люкс", 1_000_000.0))
                    .build();
            billing.registerSubscription(email, boat);
            billing.processPaymentByEmail(email);
        } catch (InsufficientFundsException e) {
            Console.error("%s: %s", e.getClass().getSimpleName(), e.getMessage());
            Console.info("Баланс в БД не изменился: %.2f",
                    repository.findByEmail(email).orElseThrow().getBalance());
        } catch (DuplicateSubscriptionException | SubscriptionNotFoundException | PromoCodeExpiredException e) {
            Console.warn("Неожиданная ошибка: %s", e.getMessage());
        } finally {
            billing.removeSubscription(email);
            Console.info("[finally] временная запись удалена из БД");
        }
    }

    private static void scenarioInvalidEmailAndPhone(Billing billing) {
        Console.section("Сценарий 8: некорректные email и телефон");
        try {
            billing.registerSubscription("not-an-email",
                    new IndividualBoatRental("Тест Email", "+79990000004", 500.0, 1000.0));
            Console.warn("Исключение не было брошено (неожиданно)");
        } catch (InvalidEmailException | DuplicateSubscriptionException e) {
            Console.error("%s: %s", e.getClass().getSimpleName(), e.getMessage());
        }
        try {
            billing.registerSubscription("phone.test@example.com",
                    new IndividualBoatRental("Тест Телефон", "12-ab", 500.0, 1000.0));
            Console.warn("Исключение не было брошено (неожиданно)");
        } catch (InvalidPhoneException | DuplicateSubscriptionException e) {
            Console.error("%s: %s", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    private static void scenarioDataAccess() {
        Console.section("Сценарий 9: ошибка БД оборачивается в DataAccessException (SQLException внутри)");
        SubscriptionRepository broken = new SubscriptionRepository(
                "jdbc:h2:file:./no_such_dir/no_db;IFEXISTS=TRUE", DB_USER, DB_PASSWORD);
        try {
            broken.count();
            Console.warn("Исключение не было брошено (неожиданно)");
        } catch (DataAccessException e) {
            Console.error("%s: %s", e.getClass().getSimpleName(), e.getMessage());
            Console.info("Причина (cause): %s", e.getCause().getClass().getSimpleName());
        }
    }

    // ------------------------------------------------------------------ утилиты

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}