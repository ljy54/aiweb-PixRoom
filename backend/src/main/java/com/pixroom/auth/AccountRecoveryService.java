package com.pixroom.auth;

import com.pixroom.common.exception.ApiException;
import com.pixroom.common.util.RateLimiter;
import com.pixroom.user.entity.AppUser;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

@Service
class AccountRecoveryService {
    private static final int EXPIRY_MINUTES = 30;
    private static final int COOLDOWN_SECONDS = 60;
    private static final SecureRandom RANDOM = new SecureRandom();

    private enum Purpose { BIND, RESET }
    private record Account(long id, String passwordHash, String email, int authVersion) {}
    private record Delivery(String email, String token) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final PasswordEncoder passwords;
    private final AccountRecoveryMail mail;
    private final RateLimiter limiter;

    AccountRecoveryService(JdbcTemplate jdbc, PlatformTransactionManager transactions,
                           PasswordEncoder passwords, AccountRecoveryMail mail, RateLimiter limiter) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactions);
        this.passwords = passwords;
        this.mail = mail;
        this.limiter = limiter;
    }

    void requestBinding(AppUser user, String rawEmail, String password, String ip) {
        if ("demo".equalsIgnoreCase(user.getUsername())) throw ApiException.forbidden();
        mail.requireAvailable();
        limiter.check("recovery-bind:" + user.getId(), 8, Duration.ofHours(1));
        limiter.check("recovery-bind-ip:" + ip, 25, Duration.ofMinutes(15));
        String email = normalizeEmail(rawEmail);
        if (password.getBytes(StandardCharsets.UTF_8).length > 72 || !passwords.matches(password, user.getPasswordHash())) {
            throw ApiException.badRequest("当前密码不正确");
        }
        limiter.check("recovery-bind-recipient:" + email, 5, Duration.ofHours(1));
        Delivery delivery = transactions.execute(status -> {
            Account account = lockAccount(user.getId());
            if (account == null || account.authVersion() != user.getAuthVersion()) throw ApiException.unauthorized();
            if (email.equals(account.email())) throw ApiException.badRequest("此邮箱已经绑定");
            Delivery issued = issue(account.id(), Purpose.BIND, email);
            if (issued == null) throw ApiException.tooManyRequests("请等一分钟再发送验证邮件");
            return issued;
        });
        mail.enqueue(() -> mail.send(delivery.email(), delivery.token(), true, EXPIRY_MINUTES));
    }

    void requestReset(String rawEmail, String ip) {
        mail.requireAvailable();
        limiter.check("recovery-request:" + ip, 30, Duration.ofMinutes(15));
        String email = normalizeEmail(rawEmail);
        // 查询账号和投递都在队列中，公开接口对未知邮箱返回相同结果。
        mail.enqueue(() -> {
            Delivery delivery = transactions.execute(status -> {
                Long id = accountIdForEmail(email);
                Account account = id == null ? null : lockAccount(id);
                if (account == null || !email.equals(account.email())) return null;
                return issue(account.id(), Purpose.RESET, account.email());
            });
            if (delivery != null) mail.send(delivery.email(), delivery.token(), false, EXPIRY_MINUTES);
        });
    }

    void confirmBinding(String token, String ip) {
        confirm(token, Purpose.BIND, null, ip);
    }

    void confirmReset(String token, String password, String ip) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("密码不能超过 72 字节");
        }
        confirm(token, Purpose.RESET, password, ip);
    }

    private void confirm(String token, Purpose purpose, String password, String ip) {
        limiter.check("recovery-confirm:" + ip, 30, Duration.ofMinutes(15));
        String hash = hashToken(token);
        transactions.executeWithoutResult(status -> {
            Long id = jdbc.query("SELECT user_id FROM account_recovery_token WHERE token_hash=? AND purpose=?",
                    (row, index) -> row.getLong(1), hash, purpose.name()).stream().findFirst().orElse(null);
            Account account = id == null ? null : lockAccount(id);
            if (account == null) throw invalidLink();
            // 与发令牌走同样的锁顺序，锁住账号后重新读取令牌，拒绝并发重放。
            String email = jdbc.query("""
                    SELECT email FROM account_recovery_token
                    WHERE user_id=? AND purpose=? AND token_hash=? AND expires_at>? FOR UPDATE
                    """, (row, index) -> row.getString(1), id, purpose.name(), hash, now())
                    .stream().findFirst().orElseThrow(AccountRecoveryService::invalidLink);
            if (purpose == Purpose.BIND) {
                try {
                    jdbc.update("UPDATE app_user SET recovery_email=? WHERE id=?", email, id);
                } catch (DuplicateKeyException used) {
                    throw ApiException.conflict("此邮箱无法绑定");
                }
            } else {
                if (!email.equals(account.email())) throw invalidLink();
                jdbc.update("UPDATE app_user SET password_hash=?, auth_version=auth_version+1 WHERE id=?",
                        passwords.encode(password), id);
            }
            jdbc.update("DELETE FROM account_recovery_token WHERE user_id=?", id);
        });
    }

    private Delivery issue(long userId, Purpose purpose, String email) {
        LocalDateTime created = now();
        String kind = purpose.name();
        LocalDateTime lastIssue = jdbc.query("""
                SELECT created_at FROM account_recovery_token WHERE user_id=? AND purpose=? FOR UPDATE
                """, (row, index) -> row.getObject(1, LocalDateTime.class), userId, kind)
                .stream().findFirst().orElse(null);
        if (lastIssue != null && lastIssue.isAfter(created.minusSeconds(COOLDOWN_SECONDS))) return null;
        jdbc.update("DELETE FROM account_recovery_token WHERE user_id=? AND purpose=?", userId, kind);
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.update("""
                INSERT INTO account_recovery_token(user_id,purpose,token_hash,email,created_at,expires_at)
                VALUES (?,?,?,?,?,?)
                """, userId, kind, hashToken(token), email, created, created.plusMinutes(EXPIRY_MINUTES));
        return new Delivery(email, token);
    }

    private Long accountIdForEmail(String email) {
        return jdbc.query("SELECT id FROM app_user WHERE recovery_email=?", (row, index) -> row.getLong(1), email)
                .stream().findFirst().orElse(null);
    }

    private Account lockAccount(long id) {
        return jdbc.query("""
                SELECT id,password_hash,recovery_email,auth_version FROM app_user WHERE id=? AND status='ACTIVE' FOR UPDATE
                """, (row, index) -> new Account(row.getLong(1), row.getString(2), row.getString(3), row.getInt(4)), id)
                .stream().findFirst().orElse(null);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static ApiException invalidLink() {
        return ApiException.badRequest("链接无效或已过期，请重新申请");
    }

    private static String hashToken(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
