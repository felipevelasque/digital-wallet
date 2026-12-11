package com.felipevelasque.wallet.user.domain;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;

/** The CPF/CNPJ is malformed, has wrong check digits, or does not match the user type. */
public class InvalidDocumentException extends BusinessRuleException {

    public InvalidDocumentException(String message) {
        super("INVALID_DOCUMENT", message);
    }
}
