package com.sbn.wo;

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
class ProductionReportController {

    private final ProductionReportService service;

    ProductionReportController(ProductionReportService service) {
        this.service = service;
    }

    @GetMapping("/production")
    @PreAuthorize("hasAuthority('REPORT_VIEW') and hasAuthority('WO_VIEW')")
    ProductionReportResponse production(
            @RequestParam(required = false) UUID factoryId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.productionReport(factoryId, from, to);
    }

    @GetMapping("/production.csv")
    @PreAuthorize("hasAuthority('REPORT_EXPORT') and hasAuthority('WO_VIEW')")
    ResponseEntity<byte[]> productionCsv(
            @RequestParam(required = false) UUID factoryId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.productionCsv(factoryId, from, to);
    }

    @GetMapping("/output-plan")
    @PreAuthorize("hasAuthority('REPORT_VIEW') and hasAuthority('WO_VIEW')")
    OutputPlanResponse outputPlan(@RequestParam(required = false) UUID factoryId, @RequestParam(defaultValue = "7") int days) {
        return service.outputPlan(factoryId, days);
    }

    @GetMapping("/downtime-causes")
    @PreAuthorize("hasAuthority('DOWNTIME_VIEW')")
    java.util.List<DowntimeCauseRow> downtimeCauses(@RequestParam(required = false) UUID factoryId,
                                                    @RequestParam(defaultValue = "7") int days) {
        return service.downtimeCauses(factoryId, days);
    }

    @GetMapping("/oee")
    @PreAuthorize("hasAuthority('REPORT_VIEW') and hasAuthority('WO_VIEW')")
    OeeReportResponse oee(
            @RequestParam(required = false) UUID factoryId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.oeeReport(factoryId, from, to);
    }

    @GetMapping("/oee.csv")
    @PreAuthorize("hasAuthority('REPORT_EXPORT') and hasAuthority('WO_VIEW')")
    ResponseEntity<byte[]> oeeCsv(
            @RequestParam(required = false) UUID factoryId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.oeeCsv(factoryId, from, to);
    }
}
