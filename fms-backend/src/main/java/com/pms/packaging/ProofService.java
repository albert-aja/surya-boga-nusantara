package com.pms.packaging;

import com.pms.inventory.InventoryTraceQuery;
import com.pms.item.ItemInfo;
import com.pms.item.ItemQuery;
import com.pms.packaging.ProofAssembler.ComplianceFacts;
import com.pms.packaging.ProofAssembler.Inputs;
import com.pms.packaging.ProofAssembler.ItemFacts;
import com.pms.packaging.ProofAssembler.Live;
import com.pms.packaging.ProofAssembler.PlantFacts;
import com.pms.platform.compliance.LotComplianceLookup;
import com.pms.platform.scope.FactoryDirectory;
import com.pms.platform.scope.ScopeCatalog;
import com.pms.platform.scope.ScopeGuard;
import com.pms.platform.web.BusinessRuleException;
import com.pms.platform.web.NotFoundException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The pack proof of one spec version for one plant, optionally stamped for one lot. It reads and checks; the assembler composes. */
@Service
@Transactional(readOnly = true)
class ProofService {

    private static final String VIEW = "PACKAGING_VIEW";

    private final SpecService specs;
    private final PlantProfileService plants;
    private final LotPlantResolver resolver;
    private final ItemQuery items;
    private final LotComplianceLookup compliance;
    private final InventoryTraceQuery inventory;
    private final FactoryDirectory factories;
    private final ScopeCatalog catalog;
    private final ScopeGuard scope;
    private final Clock clock;
    private final JsonMapper json;

    ProofService(SpecService specs, PlantProfileService plants, LotPlantResolver resolver, ItemQuery items, LotComplianceLookup compliance,
                 InventoryTraceQuery inventory, FactoryDirectory factories, ScopeCatalog catalog, ScopeGuard scope, Clock clock, JsonMapper json) {
        this.specs = specs;
        this.plants = plants;
        this.resolver = resolver;
        this.items = items;
        this.compliance = compliance;
        this.inventory = inventory;
        this.factories = factories;
        this.catalog = catalog;
        this.scope = scope;
        this.clock = clock;
        this.json = json;
    }

    ObjectNode proof(UUID specId, int versionNo, UUID factoryId, UUID lotId, String plantCode) {
        SpecSummary spec = specs.get(specId).summary();
        VersionDetail version = specs.version(specId, versionNo);
        InventoryTraceQuery.LotHeader lot = null;
        UUID plantFactory;
        if (lotId != null) {
            lot = inventory.findLotHeader(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
            if (!lot.itemId().equals(spec.itemId())) {
                throw new BusinessRuleException("LOT_ITEM_MISMATCH", "The lot is of another product than this packaging spec");
            }
            plantFactory = resolver.resolve(lotId, "PRODUCTION".equals(lot.origin()), catalog.allFactories());
            // A plant the caller may not see is reported like an unclear one, so a lot cannot be used to probe other factories.
            if (!scope.can(VIEW, plantFactory)) throw new BusinessRuleException("LOT_PLANT_UNKNOWN", "The plant of this lot cannot be worked out for you");
            if (factoryId != null && !factoryId.equals(plantFactory)) {
                throw new BusinessRuleException("PLANT_FACTORY_MISMATCH", "The lot belongs to another plant than the factory asked for");
            }
        } else {
            if (factoryId == null) throw new BusinessRuleException("FACTORY_REQUIRED", "factoryId is required when no lot is given");
            plantFactory = factoryId;
            if (!scope.can(VIEW, plantFactory)) throw new NotFoundException("Factory not found");
        }

        PlantProfile profile = plants.activeFor(plantFactory)
                .orElseThrow(() -> new BusinessRuleException("PLANT_PRINT_PROFILE_MISSING", "The factory has no active plant print profile"));
        if (plantCode != null && !plantCode.isBlank() && !profile.plantCode().equalsIgnoreCase(plantCode.trim())) {
            throw new BusinessRuleException("PLANT_CODE_MISMATCH", "The plant print profile of this factory is " + profile.plantCode() + ", not " + plantCode.trim());
        }
        ItemInfo item = items.find(spec.itemId()).orElseThrow(() -> new BusinessRuleException("SPEC_ITEM_INVALID", "Item not found"));
        LotComplianceLookup.ItemCompliance facts = compliance.forItem(spec.itemId());

        Live live = lot == null
                ? new Live("<LOT NO>", "<BEST BEFORE>")
                : new Live(lot.lotNo(), ProofAssembler.bestBefore(lot.expiresAt(), zoneOf(plantFactory)));
        ObjectNode allergens = json.createObjectNode();
        allergens.put("id", profile.sharedLineAllergens().id());
        allergens.put("en", profile.sharedLineAllergens().en());
        return ProofAssembler.assemble(new Inputs(version.status(), version.sample() || profile.sample(), spec.market(), version.content(), new ItemFacts(item.gtin()),
                new ComplianceFacts(facts.halalRequired(), facts.bpomRegNo()),
                new PlantFacts(profile.plantCode(), profile.companyName(), profile.addressLines(), profile.halalCertId(), allergens), live,
                Instant.now(clock), specId, versionNo, plantFactory));
    }

    private ZoneId zoneOf(UUID factoryId) {
        try {
            return factories.find(factoryId).map(f -> ZoneId.of(f.timezone())).orElse(ZoneOffset.UTC);
        } catch (DateTimeException e) {
            return ZoneOffset.UTC;
        }
    }
}
