package org.ak.service.exception;

import lombok.experimental.StandardException;

/** Непроверяемое: некорректный номер телефона. */
@StandardException
public class InvalidPhoneException extends RuntimeException {
}
