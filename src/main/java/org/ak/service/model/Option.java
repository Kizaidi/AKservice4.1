package org.ak.service.model;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

/** Дополнительная опция аренды (жилет, GPS-трекер и т.д.). */
@Getter
@AllArgsConstructor
@ToString
@EqualsAndHashCode
public class Option {
    private final String name;
    private final double price;
}
