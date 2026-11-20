package com.hermeschesscoach.dto;

/** A legal acceptance and a verified mate-in-one reply, in UCI notation. */
public record RetainedOfferEvidence(String acceptanceMove, String matingReply) {}
