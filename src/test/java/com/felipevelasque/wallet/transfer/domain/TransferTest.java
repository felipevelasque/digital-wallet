package com.felipevelasque.wallet.transfer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class TransferTest {

    private static final Instant CREATED = Instant.parse("2026-12-12T12:00:00Z");
    private static final Instant LATER = CREATED.plusSeconds(1);
    private static final UUID PAYER = UUID.randomUUID();
    private static final UUID PAYEE = UUID.randomUUID();
    private static final UUID LEDGER_TRANSACTION = UUID.randomUUID();

    @Test
    void startsPendingWithNormalizedValues() {
        Transfer transfer = Transfer.request(PAYER, PAYEE, new BigDecimal("7.5"), "  Lunch ", CREATED);

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.PENDING);
        assertThat(transfer.getAmount()).isEqualTo(new BigDecimal("7.50"));
        assertThat(transfer.getDescription()).isEqualTo("Lunch");
        assertThat(transfer.getLedgerTransactionId()).isNull();
        assertThat(transfer.getFailureReason()).isNull();
        assertThat(transfer.getCreatedAt()).isEqualTo(CREATED);
        assertThat(transfer.getUpdatedAt()).isEqualTo(CREATED);
        assertThat(transfer.getPayerAccountId()).isEqualTo(PAYER);
        assertThat(transfer.getPayeeAccountId()).isEqualTo(PAYEE);
    }

    @Test
    void blankDescriptionBecomesNull() {
        assertThat(Transfer.request(PAYER, PAYEE, BigDecimal.ONE, "   ", CREATED).getDescription()).isNull();
    }

    @Test
    void completesAfterAuthorizationAndRecordsTheLedgerTransaction() {
        Transfer transfer = pending();

        transfer.authorize(CREATED);
        transfer.complete(LEDGER_TRANSACTION, LATER);

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.COMPLETED);
        assertThat(transfer.getLedgerTransactionId()).isEqualTo(LEDGER_TRANSACTION);
        assertThat(transfer.getUpdatedAt()).isEqualTo(LATER);
        assertThat(transfer.getCreatedAt()).isEqualTo(CREATED);
    }

    @Test
    void cannotCompleteWithoutAuthorization() {
        Transfer transfer = pending();

        assertThatThrownBy(() -> transfer.complete(LEDGER_TRANSACTION, LATER))
                .isInstanceOf(InvalidTransferStatusException.class)
                .hasMessage("A PENDING transfer cannot become COMPLETED.");
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.PENDING);
        assertThat(transfer.getLedgerTransactionId()).isNull();
    }

    @Test
    void cannotBeAuthorizedTwice() {
        Transfer transfer = pending();
        transfer.authorize(CREATED);

        assertThatThrownBy(() -> transfer.authorize(LATER)).isInstanceOf(InvalidTransferStatusException.class);
    }

    @Test
    void pendingTransferCanFail() {
        Transfer transfer = pending();

        transfer.fail("AUTHORIZER_DENIED", LATER);

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
        assertThat(transfer.getFailureReason()).isEqualTo("AUTHORIZER_DENIED");
        assertThat(transfer.getUpdatedAt()).isEqualTo(LATER);
    }

    @Test
    void authorizedTransferCanFail() {
        Transfer transfer = pending();
        transfer.authorize(CREATED);

        transfer.fail("AUTHORIZER_TIMEOUT", LATER);

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
    }

    @Test
    void completedTransferCannotFail() {
        Transfer transfer = completed();

        assertThatThrownBy(() -> transfer.fail("TOO_LATE", LATER))
                .isInstanceOf(InvalidTransferStatusException.class)
                .extracting("code").isEqualTo("INVALID_TRANSFER_STATUS");
        assertThat(transfer.getFailureReason()).isNull();
    }

    @Test
    void failedTransferIsFinal() {
        Transfer transfer = pending();
        transfer.fail("AUTHORIZER_DENIED", CREATED);

        assertThatThrownBy(() -> transfer.authorize(LATER)).isInstanceOf(InvalidTransferStatusException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void failureNeedsAReason(String reason) {
        Transfer transfer = pending();

        assertThatThrownBy(() -> transfer.fail(reason, LATER)).isInstanceOf(IllegalArgumentException.class);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.PENDING);
    }

    @Test
    void completionNeedsALedgerTransaction() {
        Transfer transfer = pending();
        transfer.authorize(CREATED);

        assertThatThrownBy(() -> transfer.complete(null, LATER)).isInstanceOf(NullPointerException.class);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.AUTHORIZED);
    }

    @Test
    void payerAndPayeeMustDiffer() {
        assertThatThrownBy(() -> Transfer.request(PAYER, PAYER, BigDecimal.ONE, null, CREATED))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1.00", "1.001"})
    void invalidAmountIsRejected(String amount) {
        assertThatThrownBy(() -> Transfer.request(PAYER, PAYEE, new BigDecimal(amount), null, CREATED))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ----- reversal -----

    @Test
    void payeeCanReverseACompletedTransfer() {
        Transfer transfer = completed();
        UUID reversal = UUID.randomUUID();

        transfer.checkReversibleBy(PAYEE, LATER);
        transfer.reverse(reversal, LATER);

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.REVERSED);
        assertThat(transfer.getReversalTransactionId()).isEqualTo(reversal);
        assertThat(transfer.getLedgerTransactionId()).isEqualTo(LEDGER_TRANSACTION);
        assertThat(transfer.getUpdatedAt()).isEqualTo(LATER);
    }

    @Test
    void payerCannotReverse() {
        assertThatThrownBy(() -> completed().checkReversibleBy(PAYER, LATER))
                .isInstanceOf(OnlyPayeeCanReverseException.class)
                .extracting("code").isEqualTo("ONLY_PAYEE_CAN_REVERSE");
    }

    @Test
    void reversedTransferCannotBeReversedAgain() {
        Transfer transfer = completed();
        transfer.reverse(UUID.randomUUID(), LATER);

        assertThatThrownBy(() -> transfer.checkReversibleBy(PAYEE, LATER))
                .isInstanceOf(InvalidTransferStatusException.class)
                .hasMessage("A REVERSED transfer cannot become REVERSED.");
        assertThatThrownBy(() -> transfer.reverse(UUID.randomUUID(), LATER))
                .isInstanceOf(InvalidTransferStatusException.class);
    }

    @Test
    void transferThatNeverCompletedCannotBeReversed() {
        assertThatThrownBy(() -> pending().checkReversibleBy(PAYEE, LATER))
                .isInstanceOf(InvalidTransferStatusException.class);
    }

    @Test
    void canBeReversedOnTheLastDayOfTheWindow() {
        Transfer transfer = completed();

        transfer.checkReversibleBy(PAYEE, CREATED.plus(Transfer.REVERSAL_WINDOW));
    }

    @Test
    void cannotBeReversedAfterTheWindow() {
        Instant tooLate = CREATED.plus(Transfer.REVERSAL_WINDOW).plusSeconds(1);

        assertThatThrownBy(() -> completed().checkReversibleBy(PAYEE, tooLate))
                .isInstanceOf(ReversalWindowExpiredException.class)
                .hasMessage("A transfer can be reversed up to 90 days after it was made.");
    }

    @Test
    void reversalNeedsALedgerTransaction() {
        Transfer transfer = completed();

        assertThatThrownBy(() -> transfer.reverse(null, LATER)).isInstanceOf(NullPointerException.class);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.COMPLETED);
    }

    @Test
    void involvesOnlyPayerAndPayee() {
        Transfer transfer = pending();

        assertThat(transfer.involves(PAYER)).isTrue();
        assertThat(transfer.involves(PAYEE)).isTrue();
        assertThat(transfer.involves(UUID.randomUUID())).isFalse();
    }

    private static Transfer pending() {
        return Transfer.request(PAYER, PAYEE, BigDecimal.TEN, null, CREATED);
    }

    private static Transfer completed() {
        Transfer transfer = pending();
        transfer.authorize(CREATED);
        transfer.complete(LEDGER_TRANSACTION, CREATED);
        return transfer;
    }
}
