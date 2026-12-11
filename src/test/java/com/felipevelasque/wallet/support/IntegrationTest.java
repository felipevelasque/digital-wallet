package com.felipevelasque.wallet.support;

import com.felipevelasque.wallet.TestcontainersConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Marks a full integration test: whole application + real PostgreSQL + MockMvc,
 * with the {@code test} profile (src/test/resources/application-test.yml).
 *
 * <p>Every integration test uses exactly this same configuration, so Spring builds the
 * context (and starts the PostgreSQL container) once and reuses it across all test classes.
 * Slightly different annotations on each class would start a new context and a new container.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
public @interface IntegrationTest {
}
