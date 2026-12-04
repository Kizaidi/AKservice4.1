package org.ak.service.util;

import org.ak.service.billing.Billing;
import org.ak.service.repository.SubscriptionRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UserDataGeneratorTest {

    @Test
    @DisplayName("Генератор (seed 42) сохраняет в БД ровно 50 клиентов")
    void shouldPopulateExactCount() {
        SubscriptionRepository repo = new SubscriptionRepository(
                "jdbc:h2:mem:gen_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        repo.initDatabase();
        Billing billing = new Billing((m, r) -> { }, repo);

        assertEquals(50, UserDataGenerator.populate(billing, 50, 42L));
        assertEquals(50, billing.getTotalCount());
    }
}
