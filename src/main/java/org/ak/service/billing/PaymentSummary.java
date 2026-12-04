package org.ak.service.billing;

/** Итог массовой оплаты: сколько оплат прошло и сколько отклонено. */
public record PaymentSummary(long paid, long failed) {
}
