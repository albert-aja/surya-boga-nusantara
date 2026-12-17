package com.pms.wo;

import com.pms.item.UomService;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class UomMassConverter implements MassConverter {

    private final UomService uoms;

    UomMassConverter(UomService uoms) {
        this.uoms = uoms;
    }

    @Override
    public BigDecimal toKg(UUID itemId, BigDecimal qty, String uom) {
        return uoms.convert(itemId, qty, uom.trim().toUpperCase(), "KG", 4);
    }
}
