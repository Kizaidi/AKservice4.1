package org.ak.service.util;

import lombok.extern.slf4j.Slf4j;
import net.datafaker.Faker;
import org.ak.service.billing.Billing;
import org.ak.service.exception.DuplicateSubscriptionException;
import org.ak.service.exception.InvalidEmailException;
import org.ak.service.exception.InvalidPhoneException;
import org.ak.service.model.Boat;
import org.ak.service.model.CorporateBoatRental;
import org.ak.service.model.IndividualBoatRental;
import org.ak.service.model.Option;
import org.ak.service.model.PromoCode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Генерация клиентов с помощью Datafaker (воспроизводимо: фиксированный seed). */
@Slf4j
public final class UserDataGenerator {

    private static final List<Option> OPTIONS = List.of(
            new Option("Спасательный жилет", 150.0),
            new Option("Гидрокостюм", 400.0),
            new Option("Водонепроницаемый мешок", 120.0),
            new Option("GPS-трекер", 250.0),
            new Option("Фотосъёмка", 500.0),
            new Option("Страховка", 300.0));

    private static final String[][] PROMOS = {
            {"SUMMER10", "10"}, {"WELCOME15", "15"}, {"KAYAK20", "20"},
            {"FRIEND5", "5"}, {"AK25", "25"}};

    private UserDataGenerator() {
    }

    /**
     * Регистрирует через Billing ровно count новых клиентов.
     * Дубликаты и некорректные email/телефоны пропускаются и в БД не попадают.
     * @return сколько клиентов реально сохранено
     */
    public static int populate(Billing billing, int count, long seed) {
        Random random = new Random(seed);
        Faker faker = new Faker(random);
        int created = 0;
        int attempts = 0;
        while (created < count && attempts < count * 20) {
            attempts++;
            String email = faker.internet().emailAddress();
            Boat boat = randomBoat(faker, random);
            try {
                billing.registerSubscription(email, boat);
                created++;
            } catch (DuplicateSubscriptionException | InvalidEmailException | InvalidPhoneException e) {
                log.warn("Клиент пропущен: {}", e.getMessage());
            }
        }
        return created;
    }

    private static Boat randomBoat(Faker faker, Random random) {
        String phone = "+79" + faker.number().digits(9);
        double basePrice = faker.number().numberBetween(300, 8000);
        double balance = faker.number().numberBetween(50_000, 200_000);

        List<Option> pool = new ArrayList<>(OPTIONS);
        List<Option> options = new ArrayList<>();
        int optionsCount = random.nextInt(5);              // 0..4 опции
        for (int i = 0; i < optionsCount; i++) {
            options.add(pool.remove(random.nextInt(pool.size())));
        }

        List<PromoCode> promos = new ArrayList<>();
        int promosCount = random.nextInt(3);               // 0..2 промокода
        List<String[]> promoPool = new ArrayList<>(List.of(PROMOS));
        for (int i = 0; i < promosCount; i++) {
            String[] p = promoPool.remove(random.nextInt(promoPool.size()));
            promos.add(new PromoCode(p[0], Double.parseDouble(p[1]),
                    LocalDate.now().plusDays(365 + random.nextInt(365))));
        }

        if (random.nextDouble() < 0.3) {                   // около 30 % корпоративных
            double discount = (5 + random.nextInt(26)) / 100.0;
            return new CorporateBoatRental(faker.company().name(), phone, basePrice, balance,
                    discount, options, promos);
        }
        return new IndividualBoatRental(faker.name().fullName(), phone, basePrice, balance,
                options, promos);
    }
}
