# AKservice4.1 — ЛР № 4, часть 1 (слой персистентности, H2 + JDBC)

Вариант № 6 «Прокат лодок и каяков». Продолжение ЛР № 3 (часть 2): реестр `HashMap` в `Billing`
заменён слоем доступа к данным (Repository) и файловой СУБД H2.

## Соответствие терминов задания

| Термин задания | Класс проекта |
|---|---|
| Subscription | `model.Boat` |
| UserSubscription | `model.IndividualBoatRental` |
| CorporateSubscription | `model.CorporateBoatRental` |
| Option / PromoCode | `model.Option` / `model.PromoCode` |
| subscriptions / subscription_options | `rentals` / `rental_options` (+ `rental_promos`) |
| sub_type USER / CORPORATE | `rental_type` INDIVIDUAL / CORPORATE |

## Структура

- `repository/SubscriptionRepository` — весь SQL/JDBC (PreparedStatement, try-with-resources, транзакция в `save`).
- `billing/Billing` — сервис, получает репозиторий через конструктор (DI); без JDBC-импортов.
- `exception/` — 9 исключений (+ новые `InvalidPhoneException`, `DataAccessException`).
- `resources/schema.sql` — 3 таблицы: `rentals` (PK email, есть `phone`), `rental_options`, `rental_promos` (FK, ON DELETE CASCADE).
- `Main` — демонстрация персистентности, уведомлений (email + SMS первым 10 клиентам) и 9 сценариев исключений.

## Запуск

```
mvn clean test
mvn package
java -jar target/akservice4.1-1.0.jar
```

1. **Первый запуск** — БД пуста: генерируется 30 клиентов, выводится статистика.
2. **Второй запуск** — БД `./data/ak_db.mv.db` уже заполнена: генерация пропускается,
   выводится та же статистика (выручка, VIP). Чтобы начать заново — удалите папку `data/`.

Тесты (26) используют `jdbc:h2:mem:...` и не затрагивают файловую БД.
