package com.hermeschesscoach.operations;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables the daily coach refresh job. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class CoachSchedulingConfiguration {}
