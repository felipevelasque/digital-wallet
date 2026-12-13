package com.felipevelasque.wallet.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.support.IntegrationTest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Checks the whole database, not data created here: the ledger cannot be cleaned between tests
 * (append-only), so every row any test committed must still reconcile (ADRs 4, 5, 22). Runs last
 * so it sees all of them. Plain SQL on purpose, independent of the Java code that wrote the rows.
 */
@IntegrationTest
@Order(Integer.MAX_VALUE)
class LedgerReconciliationIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void everyBalanceEqualsCreditsMinusDebits() {
        List<Map<String, Object>> mismatches = jdbc.queryForList("""
                select a.id, a.balance, coalesce(sum(case e.direction when 'CREDIT' then e.amount
                                                                      else -e.amount end), 0) as ledger_balance
                from accounts a
                left join ledger_entries e on e.account_id = a.id
                group by a.id, a.balance
                having a.balance <> coalesce(sum(case e.direction when 'CREDIT' then e.amount
                                                                   else -e.amount end), 0)""");

        assertThat(mismatches).isEmpty();
    }

    @Test
    void totalDebitsEqualTotalCredits() {
        Map<String, Object> totals = jdbc.queryForMap("""
                select coalesce(sum(amount) filter (where direction = 'DEBIT'), 0)  as debits,
                       coalesce(sum(amount) filter (where direction = 'CREDIT'), 0) as credits
                from ledger_entries""");

        assertThat((BigDecimal) totals.get("debits")).isEqualByComparingTo((BigDecimal) totals.get("credits"));
    }

    @Test
    void balancesAddUpToZero() {
        BigDecimal total = jdbc.queryForObject("select sum(balance) from accounts", BigDecimal.class);

        assertThat(total).isEqualByComparingTo("0.00");
    }

    @Test
    void everyTransactionHasOneDebitAndOneCreditOfItsAmount() {
        List<Map<String, Object>> broken = jdbc.queryForList("""
                select t.id
                from ledger_transactions t
                left join ledger_entries d on d.transaction_id = t.id and d.direction = 'DEBIT'
                left join ledger_entries c on c.transaction_id = t.id and c.direction = 'CREDIT'
                where d.id is null or c.id is null
                   or d.account_id <> t.source_account_id or c.account_id <> t.destination_account_id
                   or d.amount <> t.amount or c.amount <> t.amount""");

        assertThat(broken).isEmpty();
    }

    @Test
    void everyLedgerTransferBelongsToOneTransferWithTheSameAccountsAndAmount() {
        List<Map<String, Object>> broken = jdbc.queryForList("""
                select l.id
                from ledger_transactions l
                left join transfers t on t.ledger_transaction_id = l.id
                where l.type = 'TRANSFER'
                  and (t.id is null or t.status not in ('COMPLETED', 'REVERSED')
                       or t.payer_account_id <> l.source_account_id
                       or t.payee_account_id <> l.destination_account_id
                       or t.amount <> l.amount)""");

        assertThat(broken).isEmpty();
    }

    @Test
    void everyLedgerReversalUndoesOneReversedTransfer() {
        List<Map<String, Object>> broken = jdbc.queryForList("""
                select l.id
                from ledger_transactions l
                left join transfers t on t.reversal_transaction_id = l.id
                where l.type = 'REVERSAL'
                  and (t.id is null or t.status <> 'REVERSED'
                       or t.payee_account_id <> l.source_account_id
                       or t.payer_account_id <> l.destination_account_id
                       or t.amount <> l.amount)""");

        assertThat(broken).isEmpty();
    }

    /** Same zone as {@code app.transfer.zone}. */
    @Test
    void dailyUsageEqualsTheTransfersSentThatDay() {
        List<Map<String, Object>> mismatches = jdbc.queryForList("""
                with sent as (
                    select payer_account_id as account_id,
                           (created_at at time zone 'America/Sao_Paulo')::date as usage_date,
                           sum(amount) as amount
                    from transfers
                    where status <> 'FAILED'
                    group by 1, 2)
                select coalesce(s.account_id, u.account_id) as account_id,
                       coalesce(s.usage_date, u.usage_date) as usage_date
                from sent s
                full join daily_transfer_usage u on u.account_id = s.account_id and u.usage_date = s.usage_date
                where coalesce(s.amount, 0) <> coalesce(u.amount_used, 0)""");

        assertThat(mismatches).isEmpty();
    }

    @Test
    void transfersPointToLedgerTransactionsOfTheRightType() {
        Integer wrongType = jdbc.queryForObject("""
                select count(*) from transfers t
                left join ledger_transactions l on l.id = t.ledger_transaction_id
                left join ledger_transactions r on r.id = t.reversal_transaction_id
                where l.type <> 'TRANSFER' or r.type <> 'REVERSAL'""", Integer.class);

        assertThat(wrongType).isZero();
    }
}
