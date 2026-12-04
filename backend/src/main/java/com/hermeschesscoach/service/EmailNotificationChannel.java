package com.hermeschesscoach.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * Sends the summary by email. It stays disabled unless both an address and a
 * configured Spring Mail host are present, so the app still starts without SMTP.
 */
@Service
public class EmailNotificationChannel implements CoachNotificationChannel {

    private static final Logger LOG = LoggerFactory.getLogger(EmailNotificationChannel.class);

    private final ObjectProvider<JavaMailSender> sender;
    private final String to;
    private final String from;

    public EmailNotificationChannel(
            ObjectProvider<JavaMailSender> sender,
            @Value("${coach.notify.email-to:}") String to,
            @Value("${coach.notify.email-from:}") String from) {
        this.sender = sender;
        this.to = to == null ? "" : to.trim();
        this.from = from == null ? "" : from.trim();
    }

    @Override
    public String name() {
        return "email";
    }

    @Override
    public void send(String message) {
        if (to.isBlank() || from.isBlank()) {
            return;
        }
        JavaMailSender mail = sender.getIfAvailable();
        if (mail == null) {
            LOG.warn("Email notification configured but spring.mail.host is missing");
            return;
        }
        try {
            SimpleMailMessage mailMessage = new SimpleMailMessage();
            mailMessage.setTo(to);
            mailMessage.setFrom(from);
            mailMessage.setSubject("Hermes Chess Coach daily summary");
            mailMessage.setText(message);
            mail.send(mailMessage);
        } catch (RuntimeException failure) {
            LOG.warn("Email notification failed ({})", failure.getClass().getSimpleName());
        }
    }
}
