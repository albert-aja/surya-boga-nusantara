package com.sbn.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Guard rails from docs/architecture: PMS is standalone and modules talk through interfaces only. */
@AnalyzeClasses(packages = "com.sbn", importOptions = ImportOption.DoNotIncludeTests.class)
class StandaloneArchitectureTest {

    @ArchTest
    static final ArchRule pmsNeverDependsOnSms =
            noClasses().that().resideInAPackage("com.sbn..")
                    .should().dependOnClassesThat().resideInAPackage("com.sms..")
                    .because("PMS must run without any SMS code, database or service");

    @ArchTest
    static final ArchRule orgDoesNotTouchIam =
            noClasses().that().resideInAPackage("com.sbn.org..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.iam..")
                    .because("modules interact through platform interfaces, not each other's classes");

    @ArchTest
    static final ArchRule iamDoesNotTouchOrg =
            noClasses().that().resideInAPackage("com.sbn.iam..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.org..")
                    .because("iam verifies locations through platform.scope.LocationDirectory");

    @ArchTest
    static final ArchRule platformDoesNotDependOnOrg =
            noClasses().that().resideInAPackage("com.sbn.platform..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.org..")
                    .because("platform is the foundation; org implements platform interfaces, not the reverse");

    /** Scoped data must be read through the service that applies ScopeContext (docs 02 §9 data-layer guard). */
    @ArchTest
    static final ArchRule orgRepositoriesAreOnlyUsedByOrgService =
            classes().that().resideInAPackage("com.sbn.org..")
                    .and().areAssignableTo(org.springframework.data.repository.Repository.class)
                    .should().onlyHaveDependentClassesThat().haveSimpleName("OrgService")
                    .because("controllers and other classes must not fetch scoped aggregates without the scope checks in OrgService");

    @ArchTest
    static final ArchRule itemModuleDoesNotTouchOrgOrIam =
            noClasses().that().resideInAPackage("com.sbn.item..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.sbn.org..", "com.sbn.iam..")
                    .because("item reaches locations only through platform.scope interfaces (ScopeCatalog, LocationDirectory)");

    @ArchTest
    static final ArchRule itemRepositoriesAreOnlyUsedByItemServices =
            classes().that().resideInAPackage("com.sbn.item..")
                    .and().areAssignableTo(org.springframework.data.repository.Repository.class)
                    .should().onlyHaveDependentClassesThat().haveSimpleNameEndingWith("Service")
                    .because("scoped item data must be read through services that apply the scope and permission checks");

    @ArchTest
    static final ArchRule inventoryDoesNotTouchOrgOrIam =
            noClasses().that().resideInAPackage("com.sbn.inventory..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.sbn.org..", "com.sbn.iam..")
                    .because("inventory reaches locations through platform.scope interfaces only");

    @ArchTest
    static final ArchRule inventoryUsesOnlyThePublicItemApi =
            noClasses().that().resideInAPackage("com.sbn.inventory..")
                    .should().dependOnClassesThat(JavaClass.Predicates.resideInAPackage("com.sbn.item..").and(
                            new DescribedPredicate<JavaClass>("not part of the item module's public API") {
                                @Override public boolean test(JavaClass c) {
                                    return !java.util.Set.of("ItemQuery", "ItemInfo", "ReorderTarget", "ItemUsageChecker", "UomService").contains(c.getSimpleName());
                                }
                            }))
                    .because("inventory may only use ItemQuery, ItemInfo, ItemUsageChecker and UomService from the item module");

    @ArchTest
    static final ArchRule inventoryRepositoriesAreOnlyUsedByInventoryServices =
            classes().that().resideInAPackage("com.sbn.inventory..")
                    .and().areAssignableTo(org.springframework.data.repository.Repository.class)
                    .should().onlyHaveDependentClassesThat().haveSimpleNameEndingWith("Service");

    @ArchTest
    static final ArchRule procurementDoesNotTouchOrgOrIam =
            noClasses().that().resideInAPackage("com.sbn.procurement..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.sbn.org..", "com.sbn.iam..")
                    .because("procurement reaches locations through platform.scope interfaces only");

    @ArchTest
    static final ArchRule nobodyDependsOnProcurement =
            noClasses().that().resideOutsideOfPackage("com.sbn.procurement..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.procurement..")
                    .because("procurement sits on top of inventory and item; the dependency never points back");

    @ArchTest
    static final ArchRule procurementUsesOnlyThePublicInventoryAndItemApis =
            noClasses().that().resideInAPackage("com.sbn.procurement..")
                    .should().dependOnClassesThat(JavaClass.Predicates.resideInAnyPackage("com.sbn.inventory..", "com.sbn.item..").and(
                            new DescribedPredicate<JavaClass>("not part of the public API of inventory or item") {
                                @Override public boolean test(JavaClass c) {
                                    return !java.util.Set.of("InventoryPostingService", "PostingCommand", "PostingResult", "LotSpec", "MovementKind", "InventoryClass",
                                            "ItemQuery", "ItemInfo", "UomService").contains(c.getSimpleName());
                                }
                            }))
                    .because("procurement posts stock only through InventoryPostingService and reads items only through ItemQuery/UomService");

    @ArchTest
    static final ArchRule procurementRepositoriesAreOnlyUsedByProcurementServices =
            classes().that().resideInAPackage("com.sbn.procurement..")
                    .and().areAssignableTo(org.springframework.data.repository.Repository.class)
                    .should().onlyHaveDependentClassesThat().haveSimpleNameEndingWith("Service");

    @ArchTest
    static final ArchRule complianceDoesNotTouchProcurementOrOrg =
            noClasses().that().resideInAPackage("com.sbn.compliance..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.sbn.procurement..", "com.sbn.org..", "com.sbn.iam..")
                    .because("compliance is reached from procurement through platform.compliance interfaces, never the reverse");

    @ArchTest
    static final ArchRule coldChainUsesOnlyPublicApis =
            noClasses().that().resideInAPackage("com.sbn.coldchain..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.sbn.org..", "com.sbn.iam..", "com.sbn.procurement..",
                            "com.sbn.wo..", "com.sbn.qc..", "com.sbn.packing..", "com.sbn.compliance..")
                    .because("cold chain reads inventory only through StockLotQuery/LotQuery and locations through platform.scope");

    @ArchTest
    static final ArchRule nobodyDependsOnColdChain =
            noClasses().that().resideOutsideOfPackage("com.sbn.coldchain..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.coldchain..")
                    .because("cold chain sits on top of inventory and the engine; the dependency never points back");

    @ArchTest
    static final ArchRule traceUsesOnlyPlatformAndInventoryQueries =
            noClasses().that().resideInAPackage("com.sbn.trace..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.sbn.wo..", "com.sbn.procurement..", "com.sbn.qc..",
                            "com.sbn.org..", "com.sbn.iam..", "com.sbn.packing..", "com.sbn.compliance..", "com.sbn.coldchain..")
                    .because("trace reaches production, receipts and recalls only through platform.trace seams and inventory queries");

    @ArchTest
    static final ArchRule nobodyDependsOnTrace =
            noClasses().that().resideOutsideOfPackage("com.sbn.trace..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.trace..")
                    .because("other modules use the platform.trace.LotLineage seam, never the trace module itself");

    @ArchTest
    static final ArchRule packagingUsesOnlyPublicApis =
            noClasses().that().resideInAPackage("com.sbn.packaging..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.sbn.wo..", "com.sbn.procurement..", "com.sbn.qc..",
                            "com.sbn.org..", "com.sbn.iam..", "com.sbn.packing..", "com.sbn.compliance..", "com.sbn.coldchain..",
                            "com.sbn.trace..", "com.sbn.process..", "com.sbn.cost..", "com.sbn.bom..", "com.sbn.routing..")
                    .because("packaging reaches other modules only through platform seams, the item and inventory query APIs and approvals");

    @ArchTest
    static final ArchRule packagingUsesOnlyPublicItemAndInventoryApis =
            noClasses().that().resideInAPackage("com.sbn.packaging..")
                    .should().dependOnClassesThat(JavaClass.Predicates.resideInAPackage("com.sbn.item..").and(
                            new DescribedPredicate<JavaClass>("not ItemQuery or ItemInfo") {
                                @Override public boolean test(JavaClass c) {
                                    return !java.util.Set.of("ItemQuery", "ItemInfo").contains(c.getSimpleName());
                                }
                            }).or(JavaClass.Predicates.resideInAPackage("com.sbn.inventory..").and(
                            new DescribedPredicate<JavaClass>("not InventoryTraceQuery or one of its nested types") {
                                @Override public boolean test(JavaClass c) {
                                    return !c.getName().startsWith("com.sbn.inventory.InventoryTraceQuery");
                                }
                            })))
                    .because("packaging may use only ItemQuery, ItemInfo and InventoryTraceQuery from the item and inventory modules");

    @ArchTest
    static final ArchRule nobodyDependsOnPackaging =
            noClasses().that().resideOutsideOfPackage("com.sbn.packaging..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.packaging..")
                    .because("the packaging module sits on top of the platform seams; the dependency never points back");

    @ArchTest
    static final ArchRule processUsesOnlyEngineAndPlatform =
            noClasses().that().resideInAPackage("com.sbn.process..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.sbn.wo..", "com.sbn.procurement..", "com.sbn.qc..", "com.sbn.inventory..",
                            "com.sbn.packing..", "com.sbn.compliance..", "com.sbn.coldchain..", "com.sbn.trace..", "com.sbn.org..", "com.sbn.iam..")
                    .because("process checks are pure engine runs on a referenced subject; they read no other module");

    @ArchTest
    static final ArchRule nobodyDependsOnProcess =
            noClasses().that().resideOutsideOfPackage("com.sbn.process..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.process..")
                    .because("the process module sits on top of the engine; the dependency never points back");

    @ArchTest
    static final ArchRule bomUsesOnlyPublicItemApis =
            noClasses().that().resideInAPackage("com.sbn.bom..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.sbn.org..", "com.sbn.iam..", "com.sbn.inventory..")
                    .because("bom reaches items through ItemQuery/UomService and never touches other modules");

    @ArchTest
    static final ArchRule itemAndInventoryDoNotDependOnBom =
            noClasses().that().resideInAnyPackage("com.sbn.item..", "com.sbn.inventory..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.bom..")
                    .because("dependencies point from production to masters, never back");

    @ArchTest
    static final ArchRule routingUsesOnlyPublicApis =
            noClasses().that().resideInAPackage("com.sbn.routing..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.sbn.org..", "com.sbn.iam..", "com.sbn.inventory..", "com.sbn.bom..")
                    .because("routing reaches items through ItemQuery and workstations through WorkstationDirectory");

    @ArchTest
    static final ArchRule mastersDoNotDependOnRouting =
            noClasses().that().resideInAnyPackage("com.sbn.item..", "com.sbn.inventory..", "com.sbn.bom..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.routing..")
                    .because("dependencies point from production to masters, never back");

    @ArchTest
    static final ArchRule workOrdersUseOnlyPublicApis =
            noClasses().that().resideInAPackage("com.sbn.wo..")
                    .should().dependOnClassesThat(JavaClass.Predicates.resideInAnyPackage("com.sbn.org..", "com.sbn.iam..", "com.sbn.procurement..").or(
                            JavaClass.Predicates.resideInAnyPackage("com.sbn.bom..", "com.sbn.routing..", "com.sbn.inventory..", "com.sbn.item..").and(
                                    new DescribedPredicate<JavaClass>("not part of the public API of bom, routing, inventory or item") {
                                        @Override public boolean test(JavaClass c) {
                                            String top = c.getName().replaceAll("\\$.*", "").replaceAll(".*\\.", "");
                                            return !java.util.Set.of("BomQuery", "RoutingQuery", "InventoryPostingService", "PostingCommand", "PostingResult", "LotSpec", "MovementKind",
                                                    "InventoryClass", "LotQuery", "ReservationService", "InventoryTraceQuery", "StockAvailabilityQuery", "ItemQuery", "ItemInfo", "UomService").contains(top);
                                        }
                                    })))
                    .because("wo reaches other modules only through their public APIs and locations through platform.scope interfaces");

    @ArchTest
    static final ArchRule nobodyDependsOnWorkOrders =
            noClasses().that().resideOutsideOfPackage("com.sbn.wo..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.wo..")
                    .because("work orders sit on top of the masters; the dependency never points back");

    @ArchTest
    static final ArchRule notificationUsesOnlyPlatformAndScope =
            noClasses().that().resideInAPackage("com.sbn.notification..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.sbn.org..", "com.sbn.iam..", "com.sbn.item..", "com.sbn.inventory..",
                            "com.sbn.procurement..", "com.sbn.bom..", "com.sbn.routing..", "com.sbn.wo..", "com.sbn.qc..")
                    .because("notification consumes platform domain events and resolves recipients via platform.scope interfaces only");

    @ArchTest
    static final ArchRule nobodyDependsOnNotification =
            noClasses().that().resideOutsideOfPackage("com.sbn.notification..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.notification..")
                    .because("producers emit platform.events instead of coupling to notification");

    @ArchTest
    static final ArchRule qcUsesOnlyPublicApis =
            noClasses().that().resideInAPackage("com.sbn.qc..")
                    .should().dependOnClassesThat(JavaClass.Predicates.resideInAnyPackage(
                                    "com.sbn.org..", "com.sbn.iam..", "com.sbn.procurement..",
                                    "com.sbn.bom..", "com.sbn.routing..", "com.sbn.wo..", "com.sbn.notification..")
                            .or(JavaClass.Predicates.resideInAnyPackage("com.sbn.item..", "com.sbn.inventory..").and(
                                    new DescribedPredicate<JavaClass>("not part of the public API of item or inventory") {
                                        @Override public boolean test(JavaClass c) {
                                            String top = c.getName().replaceAll("\\$.*", "").replaceAll(".*\\.", "");
                                            return !java.util.Set.of("ItemQuery", "ItemInfo", "UomService",
                                                    "LotQuery", "LotStatusService", "InventoryTraceQuery").contains(top);
                                        }
                                    })))
                    .because("qc reaches items via ItemQuery/UomService, lots via LotQuery/LotStatusService, and locations via platform.scope");

    @ArchTest
    static final ArchRule nobodyDependsOnQc =
            noClasses().that().resideOutsideOfPackage("com.sbn.qc..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.qc..")
                    .because("other modules talk to quality via platform.qc.IncomingQcGate and platform.events");

    @ArchTest
    static final ArchRule costUsesOnlyPublicApis =
            noClasses().that().resideInAPackage("com.sbn.cost..")
                    .should().dependOnClassesThat(JavaClass.Predicates.resideInAnyPackage(
                                    "com.sbn.org..", "com.sbn.iam..", "com.sbn.inventory..",
                                    "com.sbn.procurement..", "com.sbn.wo..", "com.sbn.qc..", "com.sbn.notification..")
                            .or(JavaClass.Predicates.resideInAnyPackage("com.sbn.item..", "com.sbn.bom..", "com.sbn.routing..").and(
                                    new DescribedPredicate<JavaClass>("not part of the public API of item, bom, or routing") {
                                        @Override public boolean test(JavaClass c) {
                                            String top = c.getName().replaceAll("\\$.*", "").replaceAll(".*\\.", "");
                                            return !java.util.Set.of("ItemQuery", "ItemInfo", "UomService", "BomQuery", "RoutingQuery")
                                                    .contains(top);
                                        }
                                    })))
                    .because("cost reaches masters via ItemQuery/UomService/BomQuery/RoutingQuery and locations via platform.scope");

    @ArchTest
    static final ArchRule costRepositoriesAreOnlyUsedByCostServices =
            classes().that().resideInAPackage("com.sbn.cost..")
                    .and().areAssignableTo(org.springframework.data.repository.Repository.class)
                    .should().onlyHaveDependentClassesThat().haveSimpleNameEndingWith("Service")
                    .because("scoped cost data must be read through services that enforce factory scope and lifecycle rules");

    @ArchTest
    static final ArchRule nobodyDependsOnCost =
            noClasses().that().resideOutsideOfPackage("com.sbn.cost..")
                    .should().dependOnClassesThat().resideInAPackage("com.sbn.cost..")
                    .because("cost sits downstream of masters and routings; masters never depend on cost");

    @ArchTest
    static final ArchRule approvalUsesOnlyPlatform =
            noClasses().that().resideInAPackage("com.sbn.approval..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.sbn.org..", "com.sbn.iam..", "com.sbn.item..", "com.sbn.inventory..",
                            "com.sbn.procurement..", "com.sbn.bom..", "com.sbn.routing..", "com.sbn.wo..",
                            "com.sbn.qc..", "com.sbn.cost..", "com.sbn.notification..")
                    .because("approval engine depends only on platform and invokes business callbacks via ApprovalOutcomeHandler");

    @ArchTest
    static final ArchRule otherModulesUseOnlyApprovalPublicApi =
            noClasses().that().resideOutsideOfPackage("com.sbn.approval..")
                    .should().dependOnClassesThat(JavaClass.Predicates.resideInAPackage("com.sbn.approval..").and(
                            new DescribedPredicate<JavaClass>("not part of the public API of approval") {
                                @Override public boolean test(JavaClass c) {
                                    String top = c.getName().replaceAll("\\$.*", "").replaceAll(".*\\.", "");
                                    return !java.util.Set.of("ApprovalService", "ApprovalOutcomeHandler",
                                            "ApprovalSubmitCommand", "ApprovalDtos").contains(top);
                                }
                            }))
                    .because("business modules communicate with approval only through its public service/callback API");
}
