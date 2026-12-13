package com.felipevelasque.wallet.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.account.domain.Account;
import com.felipevelasque.wallet.account.domain.InsufficientBalanceException;
import com.felipevelasque.wallet.deposit.dto.DepositRequest;
import com.felipevelasque.wallet.deposit.service.DepositService;
import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import com.felipevelasque.wallet.transfer.domain.DailyLimitExceededException;
import com.felipevelasque.wallet.transfer.domain.InvalidTransferStatusException;
import com.felipevelasque.wallet.transfer.dto.TransferRequest;
import com.felipevelasque.wallet.transfer.service.TransferService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Calls the services directly, not HTTP: what is under test is the locking in the database, and
 * MockMvc would only add noise. All tasks wait on one latch, so they really start together.
 */
@IntegrationTest
class TransferConcurrencyIntegrationTest {

    private enum Outcome { SUCCESS, INSUFFICIENT_BALANCE, ALREADY_REVERSED, DAILY_LIMIT_EXCEEDED }

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TransferService transferService;

    @Autowired
    private DepositService depositService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void hundredTransfersAgainstFiftyReaisLetExactlyFiftyThrough() throws Exception {
        TestUser payer = TestUsers.customer(mvc);
        TestUser payee = TestUsers.customer(mvc);
        deposit(payer, "50.00");

        List<Outcome> outcomes = runConcurrently(100, i -> transfer(payer, payee, "1.00"));

        assertThat(outcomes).filteredOn(Outcome.SUCCESS::equals).hasSize(50);
        assertThat(outcomes).filteredOn(Outcome.INSUFFICIENT_BALANCE::equals).hasSize(50);
        assertThat(balanceOf(payer)).isEqualByComparingTo("0.00");
        assertThat(balanceOf(payee)).isEqualByComparingTo("50.00");
        assertThat(entriesOf(payer)).isEqualTo(51);
        assertThat(entriesOf(payee)).isEqualTo(50);
    }

    @Test
    void crossedTransfersFinishWithoutDeadlock() throws Exception {
        TestUser alice = TestUsers.customer(mvc);
        TestUser bob = TestUsers.customer(mvc);
        deposit(alice, "100.00");
        deposit(bob, "100.00");

        // Half go A→B and half B→A: without the ascending lock order (ADR 18) they would deadlock.
        List<Outcome> outcomes = runConcurrently(100,
                i -> i % 2 == 0 ? transfer(alice, bob, "1.00") : transfer(bob, alice, "1.00"));

        assertThat(outcomes).containsOnly(Outcome.SUCCESS).hasSize(100);
        assertThat(balanceOf(alice)).isEqualByComparingTo("100.00");
        assertThat(balanceOf(bob)).isEqualByComparingTo("100.00");
    }

    @Test
    void concurrentDepositsAreAllCounted() throws Exception {
        TestUser user = TestUsers.customer(mvc);
        BigDecimal systemBefore = balanceOf(Account.SYSTEM_ACCOUNT_ID);

        List<Outcome> outcomes = runConcurrently(50, i -> deposit(user, "2.00"));

        assertThat(outcomes).containsOnly(Outcome.SUCCESS).hasSize(50);
        assertThat(balanceOf(user)).isEqualByComparingTo("100.00");
        // Exact because test classes run one at a time; parallel test execution would break this check.
        assertThat(balanceOf(Account.SYSTEM_ACCOUNT_ID))
                .isEqualByComparingTo(systemBefore.subtract(new BigDecimal("100.00")));
    }

    @Test
    void concurrentReversalsOfOneTransferLetExactlyOneThrough() throws Exception {
        TestUser payer = TestUsers.customer(mvc);
        TestUser payee = TestUsers.customer(mvc);
        deposit(payer, "10.00");
        // Enough for every attempt: without the transfer lock (ADR 28) all ten would get through.
        deposit(payee, "100.00");
        UUID transferId = transferService.transfer(payer.userId(), UUID.randomUUID().toString(),
                new TransferRequest(payee.email(), new BigDecimal("10.00"), null)).response().id();

        List<Outcome> outcomes = runConcurrently(10, i -> reverse(payee, transferId));

        assertThat(outcomes).filteredOn(Outcome.SUCCESS::equals).hasSize(1);
        assertThat(outcomes).filteredOn(Outcome.ALREADY_REVERSED::equals).hasSize(9);
        assertThat(balanceOf(payer)).isEqualByComparingTo("10.00");
        assertThat(balanceOf(payee)).isEqualByComparingTo("100.00");
        assertThat(entriesOf(payee)).isEqualTo(3);
    }

    @Test
    void concurrentTransfersCannotGoPastTheDailyLimit() throws Exception {
        TestUser payer = TestUsers.customer(mvc);
        TestUser payee = TestUsers.customer(mvc);
        // Twice the 10,000.00 limit, so only the limit can refuse: without the lock on the daily
        // usage (ADR 29) more than ten would get through.
        deposit(payer, "10000.00");
        deposit(payer, "10000.00");

        List<Outcome> outcomes = runConcurrently(20, i -> transfer(payer, payee, "1000.00"));

        assertThat(outcomes).filteredOn(Outcome.SUCCESS::equals).hasSize(10);
        assertThat(outcomes).filteredOn(Outcome.DAILY_LIMIT_EXCEEDED::equals).hasSize(10);
        assertThat(balanceOf(payer)).isEqualByComparingTo("10000.00");
        assertThat(balanceOf(payee)).isEqualByComparingTo("10000.00");
    }

    // ----- harness -----

    @FunctionalInterface
    private interface Task {
        Outcome run(int index);
    }

    /**
     * Any other exception (a lock timeout, a deadlock) fails the test: it surfaces from
     * {@code Future.get} instead of being counted as an outcome.
     */
    private static List<Outcome> runConcurrently(int count, Task task) throws Exception {
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
            List<Future<Outcome>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                Callable<Outcome> call = () -> {
                    ready.countDown();
                    start.await();
                    return task.run(index);
                };
                futures.add(executor.submit(call));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Outcome> outcomes = new ArrayList<>();
            for (Future<Outcome> future : futures) {
                outcomes.add(future.get(60, TimeUnit.SECONDS));
            }
            return outcomes;
        }
    }

    private Outcome transfer(TestUser payer, TestUser payee, String amount) {
        try {
            transferService.transfer(payer.userId(), UUID.randomUUID().toString(),
                    new TransferRequest(payee.email(), new BigDecimal(amount), null));
            return Outcome.SUCCESS;
        } catch (InsufficientBalanceException ex) {
            return Outcome.INSUFFICIENT_BALANCE;
        } catch (DailyLimitExceededException ex) {
            return Outcome.DAILY_LIMIT_EXCEEDED;
        }
    }

    private Outcome reverse(TestUser payee, UUID transferId) {
        try {
            transferService.reverse(payee.userId(), UUID.randomUUID().toString(), transferId);
            return Outcome.SUCCESS;
        } catch (InvalidTransferStatusException ex) {
            return Outcome.ALREADY_REVERSED;
        }
    }

    private Outcome deposit(TestUser user, String amount) {
        depositService.deposit(user.userId(), UUID.randomUUID().toString(),
                new DepositRequest(new BigDecimal(amount), null));
        return Outcome.SUCCESS;
    }

    private BigDecimal balanceOf(TestUser user) {
        return balanceOf(user.accountId());
    }

    private BigDecimal balanceOf(UUID accountId) {
        return jdbc.queryForObject("select balance from accounts where id = ?", BigDecimal.class, accountId);
    }

    private int entriesOf(TestUser user) {
        return jdbc.queryForObject("select count(*) from ledger_entries where account_id = ?", Integer.class,
                user.accountId());
    }
}
