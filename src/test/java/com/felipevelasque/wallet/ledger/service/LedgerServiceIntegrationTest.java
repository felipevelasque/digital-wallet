package com.felipevelasque.wallet.ledger.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.IllegalTransactionStateException;

@IntegrationTest
class LedgerServiceIntegrationTest {

    @Autowired
    private LedgerService ledgerService;

    @Autowired
    private MockMvcTester mvc;

    @Test
    void refusesToRunOutsideATransaction() {
        var user = TestUsers.customer(mvc);

        assertThatThrownBy(() -> ledgerService.deposit(user.accountId(), BigDecimal.TEN, null))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
