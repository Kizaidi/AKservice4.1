-- Схема БД проката лодок и каяков (H2). Скрипт идемпотентный: IF NOT EXISTS.
-- Основная таблица: одна строка = один клиент (ключ - email).
CREATE TABLE IF NOT EXISTS rentals (
    email              VARCHAR(255) PRIMARY KEY,
    phone              VARCHAR(32)  NOT NULL,
    owner_name         VARCHAR(255) NOT NULL,
    rental_type        VARCHAR(20)  NOT NULL CHECK (rental_type IN ('INDIVIDUAL', 'CORPORATE')),
    base_price         DOUBLE       NOT NULL CHECK (base_price > 0),
    balance            DOUBLE       NOT NULL CHECK (balance >= 0),
    corporate_discount DOUBLE       NOT NULL DEFAULT 0
);

-- Подключенные опции: связь один-ко-многим с rentals.
CREATE TABLE IF NOT EXISTS rental_options (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    rental_email VARCHAR(255) NOT NULL,
    option_name  VARCHAR(255) NOT NULL,
    option_price DOUBLE       NOT NULL,
    FOREIGN KEY (rental_email) REFERENCES rentals (email) ON DELETE CASCADE
);

-- Применённые промокоды: связь один-ко-многим с rentals.
CREATE TABLE IF NOT EXISTS rental_promos (
    id               INT AUTO_INCREMENT PRIMARY KEY,
    rental_email     VARCHAR(255) NOT NULL,
    promo_code       VARCHAR(100) NOT NULL,
    discount_percent DOUBLE       NOT NULL,
    expires_at       DATE         NOT NULL,
    FOREIGN KEY (rental_email) REFERENCES rentals (email) ON DELETE CASCADE
);
