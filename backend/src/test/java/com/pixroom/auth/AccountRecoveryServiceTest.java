package com.pixroom.auth;

import com.pixroom.common.exception.ApiException;
import com.pixroom.common.util.RateLimiter;
import com.pixroom.user.entity.AppUser;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AccountRecoveryServiceTest {
    private final AccountRecoveryMail mail = mock(AccountRecoveryMail.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final AppUser user = new AppUser();
    private JdbcTemplate jdbc;
    private AccountRecoveryService recovery;

    @BeforeEach
    void setup() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("""
                CREATE TABLE app_user (id BIGINT PRIMARY KEY, password_hash VARCHAR(100), recovery_email VARCHAR(254) UNIQUE,
                    auth_version INT DEFAULT 0 NOT NULL, status VARCHAR(16))
                """);
        jdbc.execute("""
                CREATE TABLE account_recovery_token (user_id BIGINT, purpose VARCHAR(8), token_hash CHAR(64) UNIQUE,
                    email VARCHAR(254), created_at TIMESTAMP(3), expires_at TIMESTAMP(3), PRIMARY KEY(user_id,purpose))
                """);
        user.setId(1L);
        user.setUsername("private_user");
        user.setPasswordHash(passwords.encode("before123"));
        jdbc.update("INSERT INTO app_user (id,password_hash,status) VALUES (1,?,'ACTIVE')", user.getPasswordHash());
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(mail).enqueue(any());
        recovery = new AccountRecoveryService(jdbc, new JdbcTransactionManager(dataSource), passwords, mail, new RateLimiter());
    }

    @Test
    void verifiedAddressIsRequiredAndTokensCannotCrossPurposesOrBeReused() {
        recovery.requestBinding(user, "Whale@example.test", "before123", "local");
        String binding = linkToken(true);
        assertThat(jdbc.queryForObject("SELECT recovery_email FROM app_user WHERE id=1", String.class)).isNull();
        assertThatThrownBy(() -> recovery.confirmReset(binding, "after1234", "local")).isInstanceOf(ApiException.class);

        recovery.confirmBinding(binding, "local");
        assertThatThrownBy(() -> recovery.confirmBinding(binding, "local")).isInstanceOf(ApiException.class);
        recovery.requestReset("WHALE@example.test", "local");
        String reset = linkToken(false);
        String stored = jdbc.queryForObject("SELECT token_hash FROM account_recovery_token", String.class);
        assertThat(stored).hasSize(64).isNotEqualTo(reset);
        recovery.confirmReset(reset, "after1234", "local");

        assertThat(passwords.matches("after1234", jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id=1", String.class))).isTrue();
        assertThat(jdbc.queryForObject("SELECT auth_version FROM app_user WHERE id=1", Integer.class)).isEqualTo(1);
        assertThatThrownBy(() -> recovery.confirmReset(reset, "other1234", "local")).isInstanceOf(ApiException.class);
    }

    @Test
    void expiredLinkLeavesPasswordAndSessionVersionUntouched() {
        jdbc.update("UPDATE app_user SET recovery_email='whale@example.test' WHERE id=1");
        recovery.requestReset("whale@example.test", "local");
        String reset = linkToken(false);
        jdbc.update("UPDATE account_recovery_token SET expires_at=?", LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1));

        assertThatThrownBy(() -> recovery.confirmReset(reset, "after1234", "local")).isInstanceOf(ApiException.class);
        assertThat(jdbc.queryForObject("SELECT auth_version FROM app_user WHERE id=1", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id=1", String.class)).isEqualTo(user.getPasswordHash());
    }

    private String linkToken(boolean binding) {
        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(mail).send(eq("whale@example.test"), token.capture(), eq(binding), eq(30));
        return token.getValue();
    }
}
