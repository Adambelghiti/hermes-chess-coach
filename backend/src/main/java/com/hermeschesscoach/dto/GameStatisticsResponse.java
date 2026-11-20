package com.hermeschesscoach.dto;

public record GameStatisticsResponse(
        PlayerStatisticsResponse white,
        PlayerStatisticsResponse black
) {}
