package com.felipevelasque.wallet.account.service;

import com.felipevelasque.wallet.account.domain.Account;
import com.felipevelasque.wallet.account.dto.AccountResponse;
import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final AccountRepository accountRepository;

    public AccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccountOf(UUID userId) {
        Account account = accountRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found."));
        return new AccountResponse(account.getId(), account.getBalance(), account.getCreatedAt());
    }
}
