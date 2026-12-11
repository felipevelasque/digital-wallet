package com.felipevelasque.wallet;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Smoke test: proves the whole application starts and can talk to a real PostgreSQL.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class WalletApplicationTests {

    @Autowired
    private DataSource dataSource;

    @Test
    void applicationStartsAndConnectsToPostgres() {
        String version = new JdbcTemplate(dataSource).queryForObject("select version()", String.class);

        assertThat(version).startsWith("PostgreSQL 17");
    }
}
