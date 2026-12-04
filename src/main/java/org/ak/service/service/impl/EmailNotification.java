package org.ak.service.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.ak.service.service.NotificationService;

@Slf4j
public class EmailNotification implements NotificationService {
    @Override
    public void sendNotification(String message, String recipient) {
        log.info("[EMAIL] На адрес <{}> отправлено письмо: {}", recipient, message);
    }
}
