package org.ak.service.exception;

import lombok.experimental.StandardException;

/** Проверяемое: клиент с таким email уже зарегистрирован. */
@StandardException
public class DuplicateSubscriptionException extends Exception {
}
