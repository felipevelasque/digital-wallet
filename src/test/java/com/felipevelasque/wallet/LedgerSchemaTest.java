package com.felipevelasque.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.felipevelasque.wallet.support.IntegrationTest;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database protects the ledger rules on its own, whatever the Java code does. Rolling back
 * the test transaction is not a DELETE, so the immutability triggers do not get in the way.
 */
@IntegrationTest
@Transactional
class LedgerSchemaTest {

    private static final UUID SYSTEM_ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    private JdbcTemplate jdbc;

    private UUID aliceAccount;
    private UUID bobAccount;

    @BeforeEach
    void createAccounts() {
        aliceAccount = createUserWithAccount("alice");
        bobAccount = createUserWithAccount("bob");
    }

    @Test
    void systemAccountIsCreatedByMigration() {
        String type = jdbc.queryForObject(
                "select type from accounts where id = ?", String.class, SYSTEM_ACCOUNT_ID);

        assertThat(type).isEqualTo("SYSTEM");
    }

    @Test
    void userAccountBalanceCannotBeNegative() {
        assertThatThrownBy(() -> jdbc.update(
                "update accounts set balance = -0.01 where id = ?", aliceAccount))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_accounts_balance");
    }

    @Test
    void systemAccountBalanceCanBeNegative() {
        int updated = jdbc.update("update accounts set balance = -100.00 where id = ?", SYSTEM_ACCOUNT_ID);

        assertThat(updated).isEqualTo(1);
    }

    @Test
    void ledgerEntriesCannotBeUpdated() {
        UUID transaction = createTransfer(aliceAccount, bobAccount, "10.00");

        assertThatThrownBy(() -> jdbc.update(
                "update ledger_entries set amount = 999.99 where transaction_id = ?", transaction))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Ledger is append-only");
    }

    @Test
    void ledgerEntriesCannotBeDeleted() {
        UUID transaction = createTransfer(aliceAccount, bobAccount, "10.00");

        assertThatThrownBy(() -> jdbc.update(
                "delete from ledger_entries where transaction_id = ?", transaction))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Ledger is append-only");
    }

    @Test
    void ledgerTransactionsCannotBeDeleted() {
        UUID transaction = createTransfer(aliceAccount, bobAccount, "10.00");

        assertThatThrownBy(() -> jdbc.update("delete from ledger_transactions where id = ?", transaction))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Ledger is append-only");
    }

    @Test
    void transactionCannotHaveTwoDebits() {
        UUID transaction = createTransfer(aliceAccount, bobAccount, "10.00");

        assertThatThrownBy(() -> insertEntry(transaction, aliceAccount, "DEBIT", "10.00"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("uk_ledger_entries_transaction_direction");
    }

    @Test
    void entryAmountMustBePositive() {
        UUID transaction = insertTransaction(aliceAccount, bobAccount, "10.00");

        assertThatThrownBy(() -> insertEntry(transaction, aliceAccount, "DEBIT", "0.00"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_ledger_entries_amount");
    }

    @Test
    void accountCannotTransferToItself() {
        assertThatThrownBy(() -> insertTransaction(aliceAccount, aliceAccount, "10.00"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_ledger_transactions_accounts");
    }

    // ----- helpers -----

    private UUID createUserWithAccount(String name) {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        // Random digits keep documents and emails unique across tests.
        String document = String.format("%011d", Math.abs(userId.getMostSignificantBits()) % 100_000_000_000L);
        jdbc.update("""
                insert into users (id, name, document, email, password_hash, type)
                values (?, ?, ?, ?, 'hash', 'CUSTOMER')""",
                userId, name, document, name + "-" + userId + "@test.com");
        jdbc.update("insert into accounts (id, user_id, type) values (?, ?, 'USER')", accountId, userId);
        return accountId;
    }

    @Test
    void completedTransferMustPointToALedgerTransaction() {
        assertThatThrownBy(() -> insertTransferRow("COMPLETED", null, null))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_transfers_ledger_transaction");
    }

    @Test
    void pendingTransferCannotPointToALedgerTransaction() {
        UUID transaction = createTransfer(aliceAccount, bobAccount, "10.00");

        assertThatThrownBy(() -> insertTransferRow("PENDING", transaction, null))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_transfers_ledger_transaction");
    }

    @Test
    void failedTransferNeedsAReason() {
        assertThatThrownBy(() -> insertTransferRow("FAILED", null, null))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_transfers_failure_reason");
    }

    @Test
    void unknownTransferStatusIsRejected() {
        assertThatThrownBy(() -> insertTransferRow("CANCELLED", null, null))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_transfers_status");
    }

    @Test
    void oneLedgerTransactionBacksOneTransferOnly() {
        UUID transaction = createTransfer(aliceAccount, bobAccount, "10.00");
        insertTransferRow("COMPLETED", transaction, null);

        assertThatThrownBy(() -> insertTransferRow("COMPLETED", transaction, null))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("uk_transfers_ledger_transaction");
    }

    @Test
    void reversedTransferMustPointToAReversalTransaction() {
        UUID transaction = createTransfer(aliceAccount, bobAccount, "10.00");

        assertThatThrownBy(() -> insertTransferRow("REVERSED", transaction, null))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_transfers_reversal_transaction");
    }

    private void insertTransferRow(String status, UUID ledgerTransaction, String failureReason) {
        jdbc.update("""
                insert into transfers (id, payer_account_id, payee_account_id, amount, status,
                                       ledger_transaction_id, failure_reason, created_at, updated_at)
                values (?, ?, ?, 10.00, ?, ?, ?, now(), now())""",
                UUID.randomUUID(), aliceAccount, bobAccount, status, ledgerTransaction, failureReason);
    }

    private UUID createTransfer(UUID source, UUID destination, String amount) {
        UUID transaction = insertTransaction(source, destination, amount);
        insertEntry(transaction, source, "DEBIT", amount);
        insertEntry(transaction, destination, "CREDIT", amount);
        return transaction;
    }

    private UUID insertTransaction(UUID source, UUID destination, String amount) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into ledger_transactions (id, type, amount, source_account_id, destination_account_id)
                values (?, 'TRANSFER', ?, ?, ?)""",
                id, new BigDecimal(amount), source, destination);
        return id;
    }

    private void insertEntry(UUID transaction, UUID account, String direction, String amount) {
        jdbc.update("""
                insert into ledger_entries (transaction_id, account_id, direction, amount)
                values (?, ?, ?, ?)""",
                transaction, account, direction, new BigDecimal(amount));
    }
}
