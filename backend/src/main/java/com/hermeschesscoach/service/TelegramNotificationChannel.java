package com.hermeschesscoach.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

/** Posts the summary through a Telegram bot. Disabled without a token and chat id. */
@Service
public class TelegramNotificationChannel implements CoachNotificationChannel {

    private static final Logger LOG = LoggerFactory.getLogger(TelegramNotificationChannel.class);
    private static final String TOKEN = "[A-Za-z0-9:_-]{20,120}";
    private static final String CHAT = "[-@A-Za-z0-9_]{1,64}";

    private final URI endpoint;
    private final String chatId;

    public TelegramNotificationChannel(
            @Value("${coach.notify.telegram-bot-token:}") String token,
            @Value("${coach.notify.telegram-chat-id:}") String chatId) {
        boolean configured = token != null && !token.isBlank()
                && chatId != null && !chatId.isBlank();
        if (!configured) {
            this.endpoint = null;
            this.chatId = null;
            return;
        }
        String cleanToken = token.trim();
        String cleanChat = chatId.trim();
        if (!cleanToken.matches(TOKEN)) {
            throw new IllegalArgumentException("Telegram bot token is invalid");
        }
        if (!cleanChat.matches(CHAT)) {
            throw new IllegalArgumentException("Telegram chat id is invalid");
        }
        this.endpoint = URI.create("https://api.telegram.org/bot" + cleanToken + "/sendMessage");
        this.chatId = cleanChat;
    }

    @Override
    public String name() {
        return "telegram";
    }

    @Override
    public void send(String message) {
        if (endpoint == null) {
            return;
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("chat_id", chatId);
            body.put("text", message);
            body.put("disable_web_page_preview", true);
            NotificationHttp.post(endpoint, NotificationHttp.json(body));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            LOG.warn("Telegram notification failed ({})", failure.getClass().getSimpleName());
        }
    }
}
