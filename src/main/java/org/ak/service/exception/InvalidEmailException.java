package org.ak.service.exception;

import lombok.experimental.StandardException;

/** Непроверяемое: некорректный email. */
@StandardException
public class InvalidEmailException extends RuntimeException {
}
