package com.budsbaz;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the budsbaz modular monolith.
 * Every direct sub-package of {@code com.budsbaz} is an application module (see CLAUDE.md).
 */
@SpringBootApplication
public class BudsbazApplication {

    public static void main(String[] args) {
        SpringApplication.run(BudsbazApplication.class, args);
    }
}
