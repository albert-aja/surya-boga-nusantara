package com.pms.coldchain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

record ZoneReading(UUID id, UUID warehouseId, Instant measuredAt, BigDecimal tempC) { }
