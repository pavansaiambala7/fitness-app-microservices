package com.fitness.common.testapp;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Minimal application for slice-testing the shared web contract. It sits in its own package
 * so its component scan sees only the probe controller, while everything from
 * {@code fitness-common} arrives through auto-configuration - exactly as in a real service.
 */
@SpringBootApplication
public class TestApplication {
}
