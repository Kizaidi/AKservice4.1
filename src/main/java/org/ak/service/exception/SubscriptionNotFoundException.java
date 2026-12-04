package org.ak.service.exception;

import lombok.experimental.StandardException;

/** Проверяемое: клиент с таким email не найден в БД. */
@StandardException
public class SubscriptionNotFoundException extends Exception {
}
