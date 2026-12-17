package com.pms.engine.rules;

import java.time.LocalDate;
import java.util.List;

public record HalalCertInput(LocalDate onDate, List<CertWindow> certs) { }
