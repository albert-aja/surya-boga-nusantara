package com.sbn.inventory;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
class InventoryReportController {

    private final InventoryReportService service;

    InventoryReportController(InventoryReportService service) {
        this.service = service;
    }

    @GetMapping("/inventory")
    @PreAuthorize("hasAuthority('REPORT_VIEW') and hasAuthority('INV_VIEW')")
    InventoryReportResponse inventory(
            @RequestParam(required = false) UUID factoryId,
            @RequestParam(required = false) String inventoryClass) {
        return service.inventoryReport(factoryId, inventoryClass);
    }

    @GetMapping("/inventory.csv")
    @PreAuthorize("hasAuthority('REPORT_EXPORT') and hasAuthority('INV_VIEW')")
    ResponseEntity<byte[]> inventoryCsv(
            @RequestParam(required = false) UUID factoryId,
            @RequestParam(required = false) String inventoryClass) {
        return service.inventoryCsv(factoryId, inventoryClass);
    }
}
