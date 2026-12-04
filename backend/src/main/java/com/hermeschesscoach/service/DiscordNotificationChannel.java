package com.hermeschesscoach.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

/** Posts the summary as a Discord webhook message. Disabled when the URL is blank. */
@Service
public class DiscordNotificationChannel implements CoachNotificationChannel {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordNotificationChannel.class);

    private final URI endpoint;

    public DiscordNotificationChannel(
            @Value("${coach.notify.discord-webhook:}") String webhook) {
        this.endpoint = NotificationHttp.webhook(webhook, "Discord webhook URL");
    }

    @Override
    public String name() {
        return "discord";
    }

    @Override
    public void send(String message) {
        if (endpoint == null) {
            return;
        }
        try {
            NotificationHttp.post(endpoint, NotificationHttp.json(
                    Map.of("content", truncate(message, 1900))));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            LOG.warn("Discord notification failed ({})", failure.getClass().getSimpleName());
        }
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
