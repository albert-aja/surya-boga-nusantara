package com.pms.wo;

import java.math.BigDecimal;
import java.util.UUID;

/** Port: express a quantity of an item in kilograms. Throws BusinessRuleException when no conversion exists. */
interface MassConverter {
    BigDecimal toKg(UUID itemId, BigDecimal qty, String uom);
}
