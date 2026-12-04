package org.ak.service.billing;

import org.ak.service.exception.*;
import org.ak.service.model.*;
import org.ak.service.repository.SubscriptionRepository;
import org.ak.service.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BillingTest {

    private SubscriptionRepository repository;
    private Billing billing;
    private final List<String> sent = new ArrayList<>();

    @BeforeEach
    void setUp() {
        // Изолированная in-memory БД для каждого теста
        repository = new SubscriptionRepository(
                "jdbc:h2:mem:billing_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        repository.initDatabase();
        NotificationService spy = (message, recipient) -> sent.add(recipient + ": " + message);
        billing = new Billing(spy, repository);
    }

    @Test
    @DisplayName("1. Цена физлица: (1000 + 100 + 200) x 0.9 = 1170")
    void shouldCalculateIndividualPrice() {
        Boat boat = IndividualBoatRental.builder().ownerName("Иван").phone("+79990000000")
                .basePrice(1000.0).balance(0.0)
                .option(new Option("Жилет", 100.0)).option(new Option("GPS", 200.0))
                .promo(new PromoCode("SUMMER10", 10.0, LocalDate.now().plusDays(5))).build();
        assertEquals(1170.0, boat.calculateBillingPrice(), 0.001);
    }

    @Test
    @DisplayName("2. Цена корпоративной аренды: (1000 + 500) x 0.8 x 0.75 = 900")
    void shouldCalculateCorporatePrice() {
        Boat boat = CorporateBoatRental.builder().ownerName("ООО").phone("+79990000000")
                .basePrice(1000.0).balance(0.0).corporateDiscount(0.25)
                .option(new Option("Страховка", 500.0))
                .promo(new PromoCode("KAYAK20", 20.0, LocalDate.now().plusDays(5))).build();
        assertEquals(900.0, boat.calculateBillingPrice(), 0.001);
    }

    @Test
    @DisplayName("3. Округление до копеек: 100.01 x 0.9 = 90.01")
    void shouldRoundToKopecks() {
        Boat boat = IndividualBoatRental.builder().ownerName("Иван").phone("+79990000000")
                .basePrice(100.01).balance(0.0)
                .promo(new PromoCode("SUMMER10", 10.0, LocalDate.now().plusDays(5))).build();
        assertEquals(90.01, boat.calculateBillingPrice(), 0.0001);
    }

    @Test
    @DisplayName("4. Отрицательная цена -> InvalidSubscriptionException")
    void shouldRejectNegativePrice() {
        assertThrows(InvalidSubscriptionException.class,
                () -> new IndividualBoatRental("Анна", "+79990000000", -150.0, 0.0));
    }

    @Test
    @DisplayName("5. Оплата для fake@mail.com -> SubscriptionNotFoundException")
    void shouldThrowWhenEmailNotFound() {
        assertThrows(SubscriptionNotFoundException.class, () -> billing.processPaymentByEmail("fake@mail.com"));
    }

    @Test
    @DisplayName("6. findVipClients: порог 1000 -> 2 записи из БД")
    void shouldFindVipClients() throws Exception {
        billing.registerSubscription("a@test.ru", new IndividualBoatRental("Дёшево", "+79990000001", 500.0, 0.0));
        billing.registerSubscription("b@test.ru", new IndividualBoatRental("Дорого", "+79990000002", 2000.0, 0.0));
        billing.registerSubscription("c@test.ru", new IndividualBoatRental("Очень", "+79990000003", 5000.0, 0.0));

        List<Boat> vip = billing.findVipClients(1000.0);

        assertEquals(2, vip.size());
        assertTrue(vip.stream().noneMatch(b -> b.getOwnerName().equals("Дёшево")));
    }

    @Test
    @DisplayName("7. calculateTotalRevenue: 1000 + 2000 + 1500 = 4500 (из БД)")
    void shouldCalculateRevenue() throws Exception {
        billing.registerSubscription("a@test.ru", new IndividualBoatRental("A", "+79990000001", 1000.0, 0.0));
        billing.registerSubscription("b@test.ru", new IndividualBoatRental("B", "+79990000002", 2000.0, 0.0));
        billing.registerSubscription("c@test.ru", new CorporateBoatRental("C", "+79990000003", 1500.0, 0.0, 0.0));
        assertEquals(4500.0, billing.calculateTotalRevenue(), 0.001);
    }

    @Test
    @DisplayName("8. Подсчёт и группировка по типу аренды")
    void shouldCountAndGroupByType() throws Exception {
        billing.registerSubscription("a@test.ru", new IndividualBoatRental("A", "+79990000001", 1000.0, 0.0));
        billing.registerSubscription("b@test.ru", new IndividualBoatRental("B", "+79990000002", 1000.0, 0.0));
        billing.registerSubscription("c@test.ru", new CorporateBoatRental("C", "+79990000003", 1000.0, 0.0, 0.1));

        assertEquals(1, billing.countByRentalType(CorporateBoatRental.class));
        Map<String, Long> groups = billing.groupCountByRentalType();
        assertEquals(2L, groups.get("IndividualBoatRental"));
        assertEquals(1L, groups.get("CorporateBoatRental"));
        assertEquals(900.0, billing.revenueByRentalType().get("CorporateBoatRental"), 0.001);
    }

    @Test
    @DisplayName("9. Оплата списывает баланс и сохраняет его в БД; нехватка средств -> InsufficientFundsException")
    void shouldChargeAndPersistBalance() throws Exception {
        billing.registerSubscription("rich@test.ru", new IndividualBoatRental("Rich", "+79990000001", 1000.0, 5000.0));
        billing.registerSubscription("poor@test.ru", new IndividualBoatRental("Poor", "+79990000002", 1000.0, 500.0));

        billing.processPaymentByEmail("rich@test.ru");
        assertEquals(4000.0, repository.findByEmail("rich@test.ru").orElseThrow().getBalance(), 0.001);
        assertEquals(1, sent.size(), "Уведомление об оплате отправлено");

        assertThrows(InsufficientFundsException.class, () -> billing.processPaymentByEmail("poor@test.ru"));
        assertEquals(500.0, repository.findByEmail("poor@test.ru").orElseThrow().getBalance(), 0.001);
    }

    @Test
    @DisplayName("10. Просроченный промокод -> PromoCodeExpiredException, баланс не списан")
    void shouldRejectExpiredPromo() throws Exception {
        Boat boat = IndividualBoatRental.builder().ownerName("Old").phone("+79990000001")
                .basePrice(1000.0).balance(5000.0)
                .promo(new PromoCode("OLD2020", 10.0, LocalDate.now().minusDays(1))).build();
        billing.registerSubscription("old@test.ru", boat);

        assertThrows(PromoCodeExpiredException.class, () -> billing.processPaymentByEmail("old@test.ru"));
        assertEquals(5000.0, repository.findByEmail("old@test.ru").orElseThrow().getBalance(), 0.001);
    }

    @Test
    @DisplayName("11. Дубликат, неверный email и телефон: исключения, в БД ничего не добавлено")
    void shouldNotStoreInvalidClients() throws Exception {
        billing.registerSubscription("ok@test.ru", new IndividualBoatRental("Ok", "+79990000001", 500.0, 0.0));

        assertThrows(DuplicateSubscriptionException.class, () ->
                billing.registerSubscription("ok@test.ru", new IndividualBoatRental("Dup", "+79990000002", 500.0, 0.0)));
        assertThrows(InvalidEmailException.class, () ->
                billing.registerSubscription("not-an-email", new IndividualBoatRental("X", "+79990000003", 500.0, 0.0)));
        assertThrows(InvalidPhoneException.class, () ->
                billing.registerSubscription("phone@test.ru", new IndividualBoatRental("Y", "abc", 500.0, 0.0)));

        assertEquals(1, billing.getTotalCount());
        assertEquals("Ok", repository.findByEmail("ok@test.ru").orElseThrow().getOwnerName());
    }

    @Test
    @DisplayName("12. processAllPayments: оплачено / отклонено")
    void shouldProcessAllPayments() throws Exception {
        billing.registerSubscription("a@test.ru", new IndividualBoatRental("A", "+79990000001", 1000.0, 5000.0));
        billing.registerSubscription("b@test.ru", new IndividualBoatRental("B", "+79990000002", 1000.0, 10.0));

        PaymentSummary summary = billing.processAllPayments();

        assertEquals(1, summary.paid());
        assertEquals(1, summary.failed());
    }
}
