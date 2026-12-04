package org.ak.service.exception;

import lombok.experimental.StandardException;

/** Проверяемое: на балансе недостаточно средств для списания. */
@StandardException
public class InsufficientFundsException extends Exception {
}
