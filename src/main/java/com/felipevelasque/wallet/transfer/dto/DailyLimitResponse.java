package com.felipevelasque.wallet.transfer.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** {@code date} is the current day in the limit's time zone, which may differ from the client's. */
public record DailyLimitResponse(LocalDate date, BigDecimal limit, BigDecimal used, BigDecimal remaining) {
}
