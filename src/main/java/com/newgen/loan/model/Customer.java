package com.newgen.loan.model;

import java.time.LocalDate;

/** Saved customer details; updates are not exposed by the console. */
public record Customer(
    long id,
    String name,
    LocalDate dateOfBirth,
    String mobile,
    String address,
    String kycType,
    String kycNumber) {}
