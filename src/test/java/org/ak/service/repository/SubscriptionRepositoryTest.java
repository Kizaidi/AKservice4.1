package org.ak.service.repository;

import org.ak.service.exception.DataAccessException;
import org.ak.service.model.Boat;
import org.ak.service.model.CorporateBoatRental;
import org.ak.service.model.IndividualBoatRental;
import org.ak.service.model.Option;
import org.ak.service.model.PromoCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Интеграционные тесты репозитория на H2 in-memory. */
class SubscriptionRepositoryTest {

    private static final String URL = "jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1";
    private SubscriptionRepository repository;

    @BeforeEach
    void setUp() throws Exception {
        repository = new SubscriptionRepository(URL, "sa", "");
        repository.initDatabase();
        try (Connection c = DriverManager.getConnection(URL, "sa", "");
             Statement s = c.createStatement()) {
            s.execute("DELETE FROM rental_options");
            s.execute("DELETE FROM rental_promos");
            s.execute("DELETE FROM rentals");
        }
    }

    private static IndividualBoatRental sampleUser() {
        return IndividualBoatRental.builder()
                .ownerName("Иван Петров").phone("+79991112233")
                .basePrice(1000.0).balance(5000.0)
                .option(new Option("Спасательный жилет", 100.0))
                .option(new Option("GPS-трекер", 200.0))
                .promo(new PromoCode("SUMMER10", 10.0, LocalDate.now().plusYears(1)))
                .build();
    }

    @Test
    @DisplayName("Save & Load: физлицо с двумя опциями и промокодом, цена совпадает")
    void shouldSaveAndLoadUserWithOptionsAndPromo() {
        IndividualBoatRental original = sampleUser();
        repository.save("ivan@test.ru", original);

        Boat loaded = repository.findByEmail("ivan@test.ru").orElseThrow();

        assertInstanceOf(IndividualBoatRental.class, loaded);
        assertEquals(2, loaded.getAppliedOptions().size());
        assertEquals(1, loaded.getAppliedPromos().size());
        assertEquals(1170.0, original.calculateBillingPrice(), 0.001); // (1000+300)*0.9
        assertEquals(original.calculateBillingPrice(), loaded.calculateBillingPrice(), 0.001);
        assertEquals(original, loaded, "Объект после загрузки должен полностью совпадать с исходным");
    }

    @Test
    @DisplayName("Телефон сохраняется и читается вместе с email")
    void shouldPersistPhone() {
        repository.save("ivan@test.ru", sampleUser());
        assertEquals("+79991112233", repository.findByEmail("ivan@test.ru").orElseThrow().getPhone());
    }

    @Test
    @DisplayName("Save & Load: корпоративная аренда восстанавливается как CorporateBoatRental")
    void shouldSaveAndLoadCorporate() {
        CorporateBoatRental corp = CorporateBoatRental.builder()
                .ownerName("ООО Вектор").phone("+78120000000")
                .basePrice(1000.0).balance(9000.0).corporateDiscount(0.25)
                .option(new Option("Страховка", 500.0))
                .promo(new PromoCode("KAYAK20", 20.0, LocalDate.now().plusDays(30)))
                .build();
        repository.save("corp@vector.ru", corp);

        Boat loaded = repository.findByEmail("corp@vector.ru").orElseThrow();

        assertInstanceOf(CorporateBoatRental.class, loaded);
        assertEquals(0.25, ((CorporateBoatRental) loaded).getCorporateDiscount(), 1e-9);
        assertEquals(900.0, loaded.calculateBillingPrice(), 0.001); // (1000+500)*0.8*0.75
    }

    @Test
    @DisplayName("Несуществующий email: Optional.empty()")
    void shouldReturnEmptyWhenNotFound() {
        assertEquals(Optional.empty(), repository.findByEmail("nobody@test.ru"));
    }

    @Test
    @DisplayName("findAll возвращает всех клиентов со своими опциями")
    void shouldFindAll() {
        repository.save("a@test.ru", sampleUser());
        repository.save("b@test.ru", new IndividualBoatRental("Без опций", "+79990000000", 500.0, 100.0));

        List<Boat> all = repository.findAll();

        assertEquals(2, all.size());
        assertEquals(2, repository.count());
        assertEquals(List.of("a@test.ru", "b@test.ru"), repository.findAllEmails());
        assertEquals(2, all.get(0).getAppliedOptions().size());
        assertTrue(all.get(1).getAppliedOptions().isEmpty());
    }

    @Test
    @DisplayName("PRIMARY KEY: повторный save с тем же email -> DataAccessException, оригинал цел")
    void shouldRejectDuplicateKeyAndKeepOriginal() {
        repository.save("ivan@test.ru", sampleUser());

        assertThrows(DataAccessException.class, () ->
                repository.save("ivan@test.ru", new IndividualBoatRental("Двойник", "+79990000000", 1.0, 1.0)));

        Boat loaded = repository.findByEmail("ivan@test.ru").orElseThrow();
        assertEquals("Иван Петров", loaded.getOwnerName());
        assertEquals(2, loaded.getAppliedOptions().size());
    }

    @Test
    @DisplayName("updateBalance сохраняет новый баланс")
    void shouldUpdateBalance() {
        repository.save("ivan@test.ru", sampleUser());
        assertTrue(repository.updateBalance("ivan@test.ru", 123.45));
        assertEquals(123.45, repository.findByEmail("ivan@test.ru").orElseThrow().getBalance(), 1e-9);
        assertFalse(repository.updateBalance("ghost@test.ru", 1.0));
    }

    @Test
    @DisplayName("FOREIGN KEY ON DELETE CASCADE: опции и промокоды удаляются вместе с клиентом")
    void shouldCascadeDelete() throws Exception {
        repository.save("ivan@test.ru", sampleUser());
        assertTrue(repository.deleteByEmail("ivan@test.ru"));

        try (Connection c = DriverManager.getConnection(URL, "sa", "");
             Statement s = c.createStatement()) {
            var rs = s.executeQuery("SELECT (SELECT COUNT(*) FROM rental_options) + "
                    + "(SELECT COUNT(*) FROM rental_promos)");
            rs.next();
            assertEquals(0, rs.getInt(1));
        }
    }

    @Test
    @DisplayName("PreparedStatement: SQL-инъекция в email не работает как код")
    void shouldBeSafeFromSqlInjection() {
        repository.save("ivan@test.ru", sampleUser());
        String evil = "x' OR '1'='1'; DROP TABLE rentals; --";

        assertTrue(repository.findByEmail(evil).isEmpty());
        assertFalse(repository.existsByEmail(evil));
        assertEquals(1, repository.count(), "Таблица цела, данные на месте");
    }

    @Test
    @DisplayName("Ошибка JDBC оборачивается в DataAccessException")
    void shouldWrapSqlException() {
        SubscriptionRepository broken =
                new SubscriptionRepository("jdbc:h2:mem:absent_db;IFEXISTS=TRUE", "sa", "");
        DataAccessException e = assertThrows(DataAccessException.class, broken::count);
        assertNotNull(e.getCause());
    }
}
