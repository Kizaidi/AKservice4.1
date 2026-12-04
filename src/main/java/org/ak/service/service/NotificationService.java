package org.ak.service.service;

/** Отправка уведомления: адресат - email или номер телефона. */
@FunctionalInterface
public interface NotificationService {
    void sendNotification(String message, String recipient);
}
