package com.hermeschesscoach.service;

/** One delivery target for the short post-refresh summary. */
public interface CoachNotificationChannel {

    String name();

    void send(String message);
}
