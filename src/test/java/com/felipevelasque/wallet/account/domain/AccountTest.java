package com.felipevelasque.wallet.account.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountTest {

    @Test
    void newAccountStartsEmpty() {
        Account account = Account.openFor(UUID.randomUUID());

        assertThat(account.getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void creditAddsToBalance() {
        Account account = Account.openFor(UUID.randomUUID());

        account.credit(new BigDecimal("10.50"));
        account.credit(new BigDecimal("0.50"));

        assertThat(account.getBalance()).isEqualByComparingTo("11.00");
    }

    @Test
    void debitSubtractsFromBalance() {
        Account account = Account.openFor(UUID.randomUUID());
        account.credit(new BigDecimal("10.00"));

        account.debit(new BigDecimal("3.25"));

        assertThat(account.getBalance()).isEqualByComparingTo("6.75");
    }

    @Test
    void debitCanEmptyTheAccount() {
        Account account = Account.openFor(UUID.randomUUID());
        account.credit(new BigDecimal("10.00"));

        account.debit(new BigDecimal("10.00"));

        assertThat(account.getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void userAccountCannotGoNegative() {
        Account account = Account.openFor(UUID.randomUUID());
        account.credit(new BigDecimal("10.00"));

        assertThatThrownBy(() -> account.debit(new BigDecimal("10.01")))
                .isInstanceOf(InsufficientBalanceException.class)
                .hasFieldOrPropertyWithValue("code", "INSUFFICIENT_BALANCE");
        assertThat(account.getBalance()).isEqualByComparingTo("10.00");
    }

    @Test
    void amountsMustBePositive() {
        Account account = Account.openFor(UUID.randomUUID());

        assertThatThrownBy(() -> account.credit(BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> account.credit(new BigDecimal("-1.00"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> account.debit(BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }
}
