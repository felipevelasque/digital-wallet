package com.felipevelasque.wallet.transfer.domain;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;
import java.math.BigDecimal;

public class DailyLimitExceededException extends BusinessRuleException {

    public DailyLimitExceededException(BigDecimal remaining) {
        super("DAILY_LIMIT_EXCEEDED",
                "Daily transfer limit exceeded: %s left for today.".formatted(remaining.toPlainString()));
    }
}
