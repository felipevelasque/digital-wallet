package com.felipevelasque.wallet.user.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class UserTest {

    private static final Document CPF = Document.of("52998224725");
    private static final Document CNPJ = Document.of("11222333000181");

    @Test
    void registersCustomerWithCpf() {
        User user = User.register("  Ana Souza ", CPF, " Ana@Mail.COM ", "{bcrypt}hash", UserType.CUSTOMER);

        assertThat(user.getName()).isEqualTo("Ana Souza");
        assertThat(user.getEmail()).isEqualTo("ana@mail.com");
        assertThat(user.getType()).isEqualTo(UserType.CUSTOMER);
        assertThat(user.getCreatedAt()).isNotNull();
    }

    @Test
    void registersMerchantWithCnpj() {
        User user = User.register("Padaria do Joao", CNPJ, "contato@padaria.com", "{bcrypt}hash", UserType.MERCHANT);

        assertThat(user.getType()).isEqualTo(UserType.MERCHANT);
    }

    @Test
    void customerCannotUseCnpj() {
        assertThatThrownBy(() -> User.register("Ana", CNPJ, "ana@mail.com", "{bcrypt}hash", UserType.CUSTOMER))
                .isInstanceOf(InvalidDocumentException.class)
                .hasMessage("A customer must be registered with a CPF.");
    }

    @Test
    void merchantCannotUseCpf() {
        assertThatThrownBy(() -> User.register("Loja", CPF, "loja@mail.com", "{bcrypt}hash", UserType.MERCHANT))
                .isInstanceOf(InvalidDocumentException.class)
                .hasMessage("A merchant must be registered with a CNPJ.");
    }
}
