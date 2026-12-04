package com.hermeschesscoach.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.Map;

/** Generic JSON webhook ({@code {"text": "..."}}); disabled when the URL is blank. */
@Service
public class WebhookNotificationChannel implements CoachNotificationChannel {

    private static final Logger LOG = LoggerFactory.getLogger(WebhookNotificationChannel.class);

    private final URI endpoint;

    public WebhookNotificationChannel(
            @Value("${coach.notify.webhook-url:}") String webhook) {
        this.endpoint = NotificationHttp.webhook(webhook, "Notification webhook URL");
    }

    @Override
    public String name() {
        return "webhook";
    }

    @Override
    public void send(String message) {
        if (endpoint == null) {
            return;
        }
        try {
            NotificationHttp.post(endpoint, NotificationHttp.json(Map.of("text", message)));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            LOG.warn("Webhook notification failed ({})", failure.getClass().getSimpleName());
        }
    }
}
