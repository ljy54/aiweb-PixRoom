package com.pixroom.auth;

import com.pixroom.common.exception.ApiException;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Component
class AccountRecoveryMail {
    private static final Logger log = LoggerFactory.getLogger(AccountRecoveryMail.class);

    private final ObjectProvider<JavaMailSender> senders;
    private final String from;
    private final String baseUrl;
    private final boolean configured;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32));

    AccountRecoveryMail(ObjectProvider<JavaMailSender> senders,
                        @Value("${spring.mail.username:}") String username,
                        @Value("${spring.mail.password:}") String password,
                        @Value("${app.account-recovery.from:}") String from,
                        @Value("${app.account-recovery.base-url}") String baseUrl) {
        this.senders = senders;
        this.from = from.isBlank() ? username : from;
        this.baseUrl = baseUrl.trim().replaceAll("/+$", "");
        this.configured = !username.isBlank() && !password.isBlank() && validBaseUrl(this.baseUrl);
    }

    private static boolean validBaseUrl(String value) {
        try {
            URI uri = URI.create(value);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null
                    && uri.getQuery() == null && uri.getFragment() == null;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    void requireAvailable() {
        if (!configured || senders.getIfAvailable() == null) {
            throw new ApiException(50301, 503, "找回密码邮件服务暂不可用");
        }
    }

    void enqueue(Runnable work) {
        try {
            executor.execute(() -> {
                try {
                    work.run();
                } catch (RuntimeException failure) {
                    // 异常消息可能包含收件地址或邮件正文。
                    log.warn("账号恢复邮件处理失败（{}）", failure.getClass().getSimpleName());
                }
            });
        } catch (RejectedExecutionException busy) {
            throw ApiException.tooManyRequests("邮件请求较多，请稍后再试");
        }
    }

    void send(String email, String token, boolean binding, int expiryMinutes) {
        String action = binding ? "验证找回邮箱" : "重置密码";
        String page = binding ? "/verify-recovery-email" : "/reset-password";
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("PixRoom · " + action);
        message.setText("请在 " + expiryMinutes + " 分钟内打开以下链接" + action + "。\n\n"
                + baseUrl + page + "#token=" + token + "\n\n如果这不是你的操作，请忽略这封邮件。\n");
        senders.getObject().send(message);
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
