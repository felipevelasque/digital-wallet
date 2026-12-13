package com.felipevelasque.wallet.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.felipevelasque.wallet.account.domain.Account;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LedgerTransactionTest {

    private static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");
    private static final UUID ACCOUNT = UUID.randomUUID();

    @Test
    void depositDebitsSystemAndCreditsTheAccount() {
        LedgerTransaction deposit = LedgerTransaction.deposit(ACCOUNT, new BigDecimal("25.00"), "salary", NOW);

        assertThat(deposit.getType()).isEqualTo(LedgerTransactionType.DEPOSIT);
        assertThat(deposit.getSourceAccountId()).isEqualTo(Account.SYSTEM_ACCOUNT_ID);
        assertThat(deposit.getDestinationAccountId()).isEqualTo(ACCOUNT);
        assertThat(deposit.getEntries())
                .extracting(LedgerEntry::getAccountId, LedgerEntry::getDirection, LedgerEntry::getAmount)
                .containsExactly(
                        tuple(Account.SYSTEM_ACCOUNT_ID, EntryDirection.DEBIT, new BigDecimal("25.00")),
                        tuple(ACCOUNT, EntryDirection.CREDIT, new BigDecimal("25.00")));
    }

    @Test
    void amountIsStoredWithTwoDecimalPlaces() {
        LedgerTransaction deposit = LedgerTransaction.deposit(ACCOUNT, new BigDecimal("10"), null, NOW);

        assertThat(deposit.getAmount()).isEqualTo(new BigDecimal("10.00"));
    }

    @Test
    void trailingZerosBeyondCentsAreAccepted() {
        LedgerTransaction deposit = LedgerTransaction.deposit(ACCOUNT, new BigDecimal("10.500"), null, NOW);

        assertThat(deposit.getAmount()).isEqualTo(new BigDecimal("10.50"));
    }

    @Test
    void fractionsOfACentAreRejectedNotRounded() {
        assertThatThrownBy(() -> LedgerTransaction.deposit(ACCOUNT, new BigDecimal("10.005"), null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void amountMustBePositive() {
        assertThatThrownBy(() -> LedgerTransaction.deposit(ACCOUNT, BigDecimal.ZERO, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LedgerTransaction.deposit(ACCOUNT, new BigDecimal("-5.00"), null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cannotDepositIntoTheSystemAccount() {
        assertThatThrownBy(() -> LedgerTransaction.deposit(Account.SYSTEM_ACCOUNT_ID, BigDecimal.TEN, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void blankDescriptionBecomesNull() {
        assertThat(LedgerTransaction.deposit(ACCOUNT, BigDecimal.TEN, "   ", NOW).getDescription()).isNull();
        assertThat(LedgerTransaction.deposit(ACCOUNT, BigDecimal.TEN, " pix ", NOW).getDescription()).isEqualTo("pix");
    }

    @Test
    void transferDebitsThePayerAndCreditsThePayee() {
        UUID payer = UUID.randomUUID();
        UUID payee = UUID.randomUUID();

        LedgerTransaction transfer = LedgerTransaction.transfer(payer, payee, new BigDecimal("7.30"), "lunch", NOW);

        assertThat(transfer.getType()).isEqualTo(LedgerTransactionType.TRANSFER);
        assertThat(transfer.getEntries())
                .extracting(LedgerEntry::getAccountId, LedgerEntry::getDirection, LedgerEntry::getAmount)
                .containsExactly(
                        tuple(payer, EntryDirection.DEBIT, new BigDecimal("7.30")),
                        tuple(payee, EntryDirection.CREDIT, new BigDecimal("7.30")));
    }

    @Test
    void transferNeverTouchesTheSystemAccount() {
        assertThatThrownBy(() -> LedgerTransaction.transfer(Account.SYSTEM_ACCOUNT_ID, ACCOUNT, BigDecimal.TEN, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LedgerTransaction.transfer(ACCOUNT, Account.SYSTEM_ACCOUNT_ID, BigDecimal.TEN, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void reversalDebitsTheOriginalPayeeAndCreditsTheOriginalPayer() {
        UUID payer = UUID.randomUUID();
        UUID payee = UUID.randomUUID();

        LedgerTransaction reversal = LedgerTransaction.reversal(payee, payer, new BigDecimal("7.30"), "lunch", NOW);

        assertThat(reversal.getType()).isEqualTo(LedgerTransactionType.REVERSAL);
        assertThat(reversal.getEntries())
                .extracting(LedgerEntry::getAccountId, LedgerEntry::getDirection, LedgerEntry::getAmount)
                .containsExactly(
                        tuple(payee, EntryDirection.DEBIT, new BigDecimal("7.30")),
                        tuple(payer, EntryDirection.CREDIT, new BigDecimal("7.30")));
    }

    @Test
    void reversalNeverTouchesTheSystemAccount() {
        assertThatThrownBy(() -> LedgerTransaction.reversal(Account.SYSTEM_ACCOUNT_ID, ACCOUNT, BigDecimal.TEN, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void transferToTheSameAccountIsRejected() {
        assertThatThrownBy(() -> LedgerTransaction.transfer(ACCOUNT, ACCOUNT, BigDecimal.TEN, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
