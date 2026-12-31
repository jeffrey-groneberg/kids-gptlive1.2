package de.jeffrey_groneberg.kidsgptlive.rest;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;

import de.jeffrey_groneberg.kidsgptlive.model.Profile;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import de.jeffrey_groneberg.kidsgptlive.model.Talk;
import de.jeffrey_groneberg.kidsgptlive.service.HistoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The same tests with the database that is used in Azure. Without Docker they are left out. */
@ActiveProfiles("postgresql")
@Testcontainers(disabledWithoutDocker = true)
class FamilyAppOnPostgresTest extends FamilyAppTest {
    @Container
    static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18-alpine");

    @Autowired
    private HistoryService history;
    @Autowired
    private TransactionTemplate transaction;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
        registry.add("spring.datasource.username", DATABASE::getUsername);
        registry.add("spring.datasource.password", DATABASE::getPassword);
        registry.add("spring.datasource.azure.passwordless-enabled", () -> false);
    }

    /** SQLite only does one thing after the other, so this can't happen there. */
    @Test
    void theTitleIsNotLostWhenSomebodySpeaksAtTheSameTime() {
        Talk talk = history.startTalk(Profile.EVERYBODY, "Neu");

        transaction.executeWithoutResult(speaking -> {
            history.addMessage(talk.getId(), Speaker.PERSON, "Und dann?", Instant.now());
            CompletableFuture.runAsync(() -> history.describe(talk.getId(), "Drachen", "Es ging um Drachen.", "dragon")).join();
        });

        assertThat(history.talk(talk.getId()).getTitle()).isEqualTo("Drachen");
    }
}
