package org.ak.service.exception;

import lombok.experimental.StandardException;

/** Непроверяемое: обёртка над техническими ошибками БД (SQLException). */
@StandardException
public class DataAccessException extends RuntimeException {
}
