package com.sbn.engine.rules;

import java.time.LocalDate;

/** One Halal certificate validity window, both ends inclusive. */
public record CertWindow(LocalDate validFrom, LocalDate validTo) { }
