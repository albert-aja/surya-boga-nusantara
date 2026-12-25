package com.sbn.packaging;

import static com.sbn.packaging.PackagingFixtures.LOKA_CONTENT;
import static com.sbn.packaging.PackagingFixtures.LOKA_EXPORT_CONTENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.platform.packaging.PackMatchPort;
import com.sbn.platform.compliance.LotReleaseBlocker;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.test.web.servlet.ResultActions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/** The match gate: what a packing run should carry, what is on the line, and whether the lot may be released. */
@Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class PackagingMatchIT extends PackingRunFixtures {

    @Autowired PackMatchPort port;
    @Autowired List<LotReleaseBlocker> blockers;

    UUID spec;
    boolean filmReady, packingReady;

    private void lokaSpec() throws Exception {
        activeProfile(fa, codeA);
        spec = activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
    }

    /** A film lot printed in-house for this plant. */
    private UUID filmRoll(String lotNo) throws Exception {
        if (!filmReady) approvedBom(film);
        filmReady = true;
        output(releasedConversion(""), UUID.randomUUID(), lotNo).andExpect(status().isOk());
        return lotId(film, lotNo);
    }

    private UUID packingRun() throws Exception {
        if (!packingReady) approvedBomOf(fg, film);
        packingReady = true;
        UUID wo = createWo(fg);
        release(wo, "").andExpect(status().isOk());
        return wo;
    }

    private void move(UUID wo, String kind, UUID lot, String qty) throws Exception {
        send(post("/api/v1/work-orders/" + wo + "/" + kind).header("Idempotency-Key", UUID.randomUUID().toString()), admin,
                "{\"warehouseId\":\"" + whA + "\",\"lines\":[{\"lineNo\":1,\"qty\":" + qty + ",\"lotId\":\"" + lot + "\"}]}")
                .andExpect(status().isOk());
    }

    private UUID makeFg(UUID wo, String lotNo) throws Exception {
        output(wo, UUID.randomUUID(), lotNo).andExpect(status().isOk());
        return lotId(fg, lotNo);
    }

    private UUID lotId(UUID item, String lotNo) {
        return jdbc.queryForObject("select id from inv.lot where item_id = ? and lot_no = ?", UUID.class, item, lotNo);
    }

    // ------------------------------------------------------------ the facts
    @Test
    void requiredOnlyForProducedLotsOfSpecItems() throws Exception {
        UUID plain = makeFg(packingRun(), "FG-PLAIN");
        assertThat(port.required(plain)).isFalse();
        lokaSpec();
        assertThat(port.required(makeFg(packingRun(), "FG-SPEC"))).isTrue();
        assertThat(port.required(receivedLot(fg, "FG-BOUGHT"))).isFalse();
    }

    @Test
    void staysRequiredAndExpectsThePinAfterTheSpecIsRetired() throws Exception {
        lokaSpec();
        UUID wo = packingRun();
        UUID lot = makeFg(wo, "FG-RET");
        send(post(SPECS + "/" + spec + "/versions/1/retire"), checker, "{\"note\":\"old\"}").andExpect(status().isOk());
        assertThat(port.required(lot)).isTrue();
        assertThat(port.requiredAtOutput(fg, wo)).isTrue();
        assertThat(port.facts(lot, List.of(), List.of()).expected()).singleElement().satisfies(a -> assertThat(a.versionNo()).isEqualTo(1));
    }

    @Test
    void expectedComesFromThePinNotTheNewerVersion() throws Exception {
        lokaSpec();
        UUID lot = makeFg(packingRun(), "FG-PIN");
        send(post(SPECS + "/" + spec + "/versions"), admin, PackagingFixtures.versionBody(LOKA_CONTENT)).andExpect(status().isCreated());
        approve(spec, 2);
        assertThat(port.facts(lot, List.of(), List.of()).expected()).singleElement().satisfies(a -> {
            assertThat(a.versionNo()).isEqualTo(1);
            assertThat(a.plantCode()).isEqualTo(codeA);
            assertThat(a.itemId()).isEqualTo(fg);
            assertThat(a.brand()).isNotBlank();
            assertThat(a.flavorCode()).isNotBlank();
        });
    }

    @Test
    void withoutAPinTheOnlyActiveSpecIsExpectedAndTwoGiveNone() throws Exception {
        UUID lot = makeFg(packingRun(), "FG-NOPIN");
        lokaSpec();
        assertThat(port.required(lot)).isTrue();
        assertThat(port.facts(lot, List.of(), List.of()).expected()).singleElement()
                .satisfies(a -> assertThat(a.plantCode()).isEqualTo(codeA));
        UUID export = draftSpec(fg, "EXPORT_SG", LOKA_EXPORT_CONTENT, film);
        approve(export, 1);
        assertThat(port.facts(lot, List.of(), List.of()).expected()).isEmpty();
    }

    @Test
    void loadedHoldsScannedAndStillIssuedPrintedRolls() throws Exception {
        lokaSpec();
        UUID issued = filmRoll("FILM-A"), returned = filmRoll("FILM-B"), scanned = filmRoll("FILM-C");
        UUID wo = packingRun();
        move(wo, "issues", issued, "0.3");
        move(wo, "issues", returned, "0.3");
        move(wo, "returns", returned, "0.3");
        UUID lot = makeFg(wo, "FG-LOADED");
        var loaded = port.facts(lot, List.of(scanned), List.of()).loaded();
        assertThat(loaded).extracting(PackMatchPort.Roll::lotNo, PackMatchPort.Roll::issued)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple("FILM-A", true),
                        org.assertj.core.groups.Tuple.tuple("FILM-C", false));
        assertThat(loaded).allSatisfy(r -> assertThat(r.art().plantCode()).isEqualTo(codeA));
        assertThat(port.facts(lot, List.of(), List.of(" FILM-A ")).loaded()).hasSize(1);
    }

    @Test
    void unknownLotNumbersAndIdsAreRefused() throws Exception {
        lokaSpec();
        UUID lot = makeFg(packingRun(), "FG-UNK");
        for (var call : List.<Runnable>of(() -> port.facts(lot, List.of(), List.of("NO-SUCH-ROLL")),
                () -> port.facts(lot, List.of(UUID.randomUUID()), List.of()))) {
            assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessRuleException.class,
                    e -> assertThat(e.code()).isEqualTo("PACKAGING_LOT_UNKNOWN"));
        }
    }

    @Test
    void theLineStateMovesWithOutputAndIssue() throws Exception {
        lokaSpec();
        UUID roll = filmRoll("FILM-T");
        UUID wo = packingRun();
        UUID lot = makeFg(wo, "FG-TIME");
        long first = port.lineState(lot);
        move(wo, "issues", roll, "0.3");
        long second = port.lineState(lot);
        assertThat(second).isGreaterThan(first);
        makeFg(wo, "FG-TIME");
        assertThat(port.lineState(lot)).isGreaterThan(second);
    }

    // ------------------------------------------------------------ the check
    private ResultActions check(User by, UUID factory, UUID lot, List<UUID> ids, List<String> nos) throws Exception {
        return check(by, factory, lot, ids, nos, UUID.randomUUID());
    }

    private ResultActions check(User by, UUID factory, UUID lot, List<UUID> ids, List<String> nos, UUID key) throws Exception {
        String body = "{\"factoryId\":\"" + factory + "\",\"packagingLotIds\":[" + quoted(ids) + "],\"packagingLotNos\":[" + quoted(nos)
                + "],\"deviceTime\":\"2026-12-24T03:00:00Z\"}";
        return send(post("/api/v1/packing/lots/" + lot + "/checks/packaging-match").header("Idempotency-Key", key.toString()), by, body);
    }

    private static String quoted(List<?> values) {
        return values.stream().map(v -> "\"" + v + "\"").collect(Collectors.joining(","));
    }

    private ResultActions view(User by, UUID factory, UUID lot) throws Exception {
        return send(get("/api/v1/packing/lots/" + lot + "/packaging-match?factoryId=" + factory), by, null);
    }

    /** A packing run with one good roll issued, and its finished lot. */
    private UUID packedLot(String roll, String lotNo) throws Exception {
        UUID film = filmRoll(roll);
        UUID wo = packingRun();
        move(wo, "issues", film, "0.3");
        return makeFg(wo, lotNo);
    }

    private UUID otherPlantRoll(String lotNo) throws Exception {
        activeProfile(fb, codeB);
        if (!filmReady) approvedBom(film);
        filmReady = true;
        output(releasedConversion("?printedForFactoryId=" + fb), UUID.randomUUID(), lotNo).andExpect(status().isOk());
        return lotId(film, lotNo);
    }

    @Test
    void aMatchingRollIsVerifiedAndTraced() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-OK", "FG-OK");
        check(admin, fa, lot, List.of(), List.of("FILM-OK")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.checkType").value("PACKAGING_MATCH")).andExpect(jsonPath("$.flagCodes").value("PACKAGING_MATCH_VERIFIED"))
                .andExpect(jsonPath("$.blocking").value(false));
        assertThat(jdbc.queryForObject("select count(*) from engine.calculation_trace where subject_id = ? and rule_code = 'PACKAGING_MATCH'",
                Integer.class, lot)).isEqualTo(1);
    }

    @Test
    void aWrongPlantRollBlocksWithItsReason() throws Exception {
        lokaSpec();
        UUID lot = makeFg(packingRun(), "FG-PLANT");
        UUID wrong = otherPlantRoll("FILM-NGW");
        check(admin, fa, lot, List.of(wrong), List.of()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.flagCodes").value("PACKAGING_MISMATCH_BLOCK,LOT_NOT_ISSUED_TO_WO,PLANT_MISMATCH"))
                .andExpect(jsonPath("$.blocking").value(true));
    }

    @Test
    void aWrongIssuedRollBlocksEvenWhenAGoodOneIsScanned() throws Exception {
        lokaSpec();
        UUID good = filmRoll("FILM-G"), wrong = otherPlantRoll("FILM-W");
        UUID wo = packingRun();
        move(wo, "issues", good, "0.3");
        move(wo, "issues", wrong, "0.3");
        UUID lot = makeFg(wo, "FG-MIX");
        check(admin, fa, lot, List.of(good), List.of()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.flagCodes").value("PACKAGING_MISMATCH_BLOCK,PLANT_MISMATCH"));
    }

    @Test
    void theViewShowsExpectedIssuedAndTheLastCheck() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-V", "FG-V");
        view(admin, fa, lot).andExpect(status().isOk()).andExpect(jsonPath("$.required").value(true))
                .andExpect(jsonPath("$.expected[0].plantCode").value(codeA)).andExpect(jsonPath("$.issued[0].lotNo").value("FILM-V"))
                .andExpect(jsonPath("$.last").doesNotExist());
        check(admin, fa, lot, List.of(), List.of("FILM-V")).andExpect(status().isCreated());
        view(admin, fa, lot).andExpect(jsonPath("$.last.blocking").value(false)).andExpect(jsonPath("$.last.stale").value(false))
                .andExpect(jsonPath("$.last.loaded[0].lotNo").value("FILM-V")).andExpect(jsonPath("$.last.loaded[0].art.versionNo").value(1));
    }

    @Test
    void refusedForAnItemWithNoSpec() throws Exception {
        UUID lot = makeFg(packingRun(), "FG-NOSPEC");
        view(admin, fa, lot).andExpect(status().isOk()).andExpect(jsonPath("$.required").value(false));
        check(admin, fa, lot, List.of(), List.of("X")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PACKAGING_MATCH_NOT_REQUIRED"));
    }

    @Test
    void notFoundForAnotherFactory() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-NF", "FG-NF");
        User stranger = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fb);
        check(stranger, fa, lot, List.of(), List.of("FILM-NF")).andExpect(status().isNotFound());
        check(stranger, fb, lot, List.of(), List.of("FILM-NF")).andExpect(status().isNotFound());
        view(stranger, fa, lot).andExpect(status().isNotFound());
        view(stranger, fb, lot).andExpect(status().isNotFound());
    }

    @Test
    void aRetriedCheckIsStoredOnce() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-R", "FG-R");
        UUID key = UUID.randomUUID();
        check(admin, fa, lot, List.of(), List.of("FILM-R"), key).andExpect(status().isCreated());
        check(admin, fa, lot, List.of(), List.of("FILM-R"), key).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select count(*) from pack.pack_check where lot_id = ?", Integer.class, lot)).isEqualTo(1);
    }

    // ------------------------------------------------------------ the gate
    private ResultActions qaRelease(User by, UUID lot) throws Exception {
        return send(post("/api/v1/packing/lots/" + lot + "/qa-release").header("Idempotency-Key", UUID.randomUUID().toString()), by,
                "{\"factoryId\":\"" + fa + "\",\"note\":\"checked on the line\"}");
    }

    private void refusedRelease(User by, UUID lot, String code) throws Exception {
        qaRelease(by, lot).andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value(code));
        assertThat(lotStatus(lot)).isEqualTo("QUARANTINE");
    }

    private String lotStatus(UUID lot) {
        return jdbc.queryForObject("select status from inv.lot where id = ?", String.class, lot);
    }

    private String blockedBecause(UUID lot) {
        return blockers.stream().map(b -> b.blockReason(lot)).flatMap(Optional::stream).collect(Collectors.joining("; "));
    }

    @Test
    void outputOfASpecItemWaitsInQuarantineEvenWithoutAQaFlag() throws Exception {
        lokaSpec();
        jdbc.update("delete from compliance.item_release_rule where item_id = ?", fg);
        UUID lot = packedLot("FILM-Q", "FG-Q");
        assertThat(lotStatus(lot)).isEqualTo("QUARANTINE");
        assertThat(blockedBecause(lot)).contains("PACKAGING_MATCH");
        check(admin, fa, lot, List.of(), List.of("FILM-Q")).andExpect(status().isCreated());
        assertThat(blockedBecause(lot)).doesNotContain("PACKAGING_MATCH");
        qaRelease(checker, lot).andExpect(status().isOk());
    }

    @Test
    void releaseIsRefusedWithoutAMatchAndAllowedAfterAPassByAnotherPerson() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-P", "FG-P");
        refusedRelease(checker, lot, "PACK_CHECK_REQUIRED");
        UUID wrong = otherPlantRoll("FILM-P-NGW");
        check(admin, fa, lot, List.of(wrong), List.of()).andExpect(status().isCreated());
        refusedRelease(checker, lot, "BLOCKING_PACK_CHECK");
        check(admin, fa, lot, List.of(), List.of("FILM-P")).andExpect(status().isCreated());
        refusedRelease(admin, lot, "FOUR_EYES_VIOLATION");
        qaRelease(checker, lot).andExpect(status().isOk());
        assertThat(lotStatus(lot)).isEqualTo("AVAILABLE");
    }

    @Test
    void aPassGoesStaleAfterMoreOutputOrAnotherRoll() throws Exception {
        lokaSpec();
        UUID film = filmRoll("FILM-S1"), next = filmRoll("FILM-S2");
        UUID wo = packingRun();
        move(wo, "issues", film, "0.3");
        UUID lot = makeFg(wo, "FG-S");
        check(admin, fa, lot, List.of(), List.of("FILM-S1")).andExpect(status().isCreated());
        makeFg(wo, "FG-S");
        refusedRelease(checker, lot, "PACK_CHECK_STALE");
        assertThat(blockedBecause(lot)).contains("out of date");
        check(admin, fa, lot, List.of(), List.of("FILM-S1")).andExpect(status().isCreated());
        move(wo, "issues", next, "0.3");
        refusedRelease(checker, lot, "PACK_CHECK_STALE");
    }

    @Test
    void stillGatedAfterTheSpecIsRetired() throws Exception {
        lokaSpec();
        approvedBomOf(fg, film);
        packingReady = true;
        UUID wo = packingRun();
        send(post(SPECS + "/" + spec + "/versions/1/retire"), checker, "{\"note\":\"old\"}").andExpect(status().isOk());
        jdbc.update("delete from compliance.item_release_rule where item_id = ?", fg);
        UUID lot = makeFg(wo, "FG-LATE");
        assertThat(lotStatus(lot)).isEqualTo("QUARANTINE");
        refusedRelease(checker, lot, "PACK_CHECK_REQUIRED");
    }

    @Test
    void anItemWithNoSpecOutputsAvailableAsBefore() throws Exception {
        jdbc.update("delete from compliance.item_release_rule where item_id = ?", fg);
        UUID lot = makeFg(packingRun(), "FG-FREE");
        assertThat(lotStatus(lot)).isEqualTo("AVAILABLE");
        assertThat(blockedBecause(lot)).isEmpty();
    }

    @Test
    void moreOutputIntoAReleasedLotHoldsItAgainUntilANewCheck() throws Exception {
        lokaSpec();
        UUID film = filmRoll("FILM-L");
        UUID wo = packingRun();
        move(wo, "issues", film, "0.3");
        UUID lot = makeFg(wo, "FG-L");
        check(admin, fa, lot, List.of(), List.of("FILM-L")).andExpect(status().isCreated());
        qaRelease(checker, lot).andExpect(status().isOk());
        makeFg(wo, "FG-L");
        refusedRelease(checker, lot, "PACK_CHECK_STALE");
    }

    // ------------------------------------------------------------ why it cannot be released
    private ResultActions eligibility(User by, UUID lot) throws Exception {
        return send(get("/api/v1/packing/lots/" + lot + "/qa-release/eligibility?factoryId=" + fa), by, null);
    }

    private void requiredProfile(String ruleCode, UUID item) {
        jdbc.update("insert into engine.process_profile(id, factory_id, rule_code, item_id, version, effective_from, status, params) "
                + "values (gen_random_uuid(), ?, ?, ?, 1, date '2026-01-01', 'ACTIVE', '{}'::jsonb)", fa, ruleCode, item);
    }

    @Test
    void eligibilityListsEveryReasonAtOnce() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-E", "FG-E");
        requiredProfile("NET_WEIGHT", fg);
        requiredProfile("MAP_GAS", fg);
        eligibility(checker, lot).andExpect(status().isOk()).andExpect(jsonPath("$.blockers.length()").value(3))
                .andExpect(jsonPath("$.blockers[0].code").value("PACK_CHECK_REQUIRED"))
                .andExpect(jsonPath("$.blockers[0].message").value("A NET_WEIGHT check is required before release"))
                .andExpect(jsonPath("$.blockers[2].message").value("A PACKAGING_MATCH check is required before release"));
        assertThat(lotStatus(lot)).isEqualTo("QUARANTINE");
    }

    @Test
    void eligibilityIsEmptyWhenReleaseWouldSucceed() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-EE", "FG-EE");
        check(admin, fa, lot, List.of(), List.of("FILM-EE")).andExpect(status().isCreated());
        eligibility(admin, lot).andExpect(jsonPath("$.blockers[0].code").value("FOUR_EYES_VIOLATION"));
        eligibility(checker, lot).andExpect(jsonPath("$.blockers.length()").value(0));
        qaRelease(checker, lot).andExpect(status().isOk());
        eligibility(checker, lot).andExpect(jsonPath("$.blockers[0].code").value("LOT_NOT_IN_QUARANTINE"));
    }

    @Test
    void eligibilityShowsAHoldFromAnotherModule() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-H", "FG-H");
        check(admin, fa, lot, List.of(), List.of("FILM-H")).andExpect(status().isCreated());
        // The BPOM blocker holds a flagged item whose registration number is gone.
        jdbc.update("update compliance.item_release_rule set bpom_reg_no = null, bpom_required = true where item_id = ?", fg);
        eligibility(checker, lot).andExpect(jsonPath("$.blockers[0].code").value("RELEASE_BLOCKED"));
    }

    @Test
    void eligibilityIsNotFoundForAnotherFactory() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-EN", "FG-EN");
        eligibility(TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fb), lot).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ from the branch review
    /** A film item printed for another product, named by that product's spec. */
    private UUID otherProductFilm() throws Exception {
        UUID otherGood = item("FINISHED_GOOD"), otherFilm = item("PACKAGING");
        jdbc.update("update item.item set gtin = ? where id = ?", PackagingFixtures.gtin(Math.abs(otherGood.hashCode()) % 1_000_000 + 3_000_000), otherGood);
        jdbc.update("insert into compliance.item_release_rule(item_id, bpom_reg_no) values (?, 'BPOM RI MD 000000000002')", otherGood);
        otherSpec = draftSpec(otherGood, "DOMESTIC_ID", LOKA_CONTENT, otherFilm);
        approve(otherSpec, 1);
        return otherFilm;
    }

    private UUID otherSpec;

    /** A recipe that takes both films, so that the wrong one can be issued at all. */
    private void recipeWithBoth(UUID otherFilm) {
        UUID bom = UUID.randomUUID(), version = UUID.randomUUID();
        jdbc.update("insert into bom.bom(id, item_id) values (?, ?)", bom, fg);
        jdbc.update("insert into bom.bom_version(id, bom_id, version_no, base_qty, base_uom, yield_pct) values (?, ?, 1, 1, 'PCS', 100)", version, bom);
        int line = 1;
        for (UUID component : List.of(film, otherFilm)) {
            jdbc.update("insert into bom.bom_line(bom_version_id, line_no, component_item_id, qty_per_base, uom, scrap_pct) values (?, ?, ?, 0.1, 'PCS', 0)",
                    version, line++, component);
        }
        jdbc.update("update bom.bom_version set status = 'APPROVED' where id = ?", version);
        jdbc.update("update bom.bom set current_version_id = ? where id = ?", version, bom);
        packingReady = true;
    }

    @Test
    void scanningAnotherProductsFilmIsRecordedAsABlock() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-MINE", "FG-OTHER");
        UUID roll = receivedLot(otherProductFilm(), "FILM-THEIRS");
        recordArt(admin, roll, versionId(otherSpec, 1), fa).andExpect(status().isOk());
        check(admin, fa, lot, List.of(), List.of("FILM-THEIRS")).andExpect(status().isCreated()).andExpect(jsonPath("$.blocking").value(true));
    }

    @Test
    void anIssuedRollOfAnotherProductWithNoArtBlocks() throws Exception {
        lokaSpec();
        UUID good = filmRoll("FILM-GOOD");
        UUID bare = receivedLot(otherProductFilm(), "FILM-BARE");
        recipeWithBoth(jdbc.queryForObject("select item_id from inv.lot where id = ?", UUID.class, bare));
        UUID wo = packingRun();
        move(wo, "issues", good, "0.3");
        send(post("/api/v1/work-orders/" + wo + "/issues").header("Idempotency-Key", UUID.randomUUID().toString()), admin,
                "{\"warehouseId\":\"" + whA + "\",\"lines\":[{\"lineNo\":2,\"qty\":0.3,\"lotId\":\"" + bare + "\"}]}").andExpect(status().isOk());
        UUID lot = makeFg(wo, "FG-BARE");
        check(admin, fa, lot, List.of(), List.of("FILM-GOOD")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.flagCodes").value(org.hamcrest.Matchers.containsString("NO_ART_RECORDED")));
    }

    @Test
    void aLotNumberOnTwoPackagingItemsIsRefused() throws Exception {
        lokaSpec();
        UUID lot = makeFg(packingRun(), "FG-DUP");
        receivedLot(film, "FILM-DUP");
        receivedLot(otherProductFilm(), "FILM-DUP");
        check(admin, fa, lot, List.of(), List.of("FILM-DUP")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PACKAGING_LOT_AMBIGUOUS"));
    }

    @Test
    void aCheckNeedsSomethingScanned() throws Exception {
        lokaSpec();
        UUID lot = packedLot("FILM-NS", "FG-NS");
        check(admin, fa, lot, List.of(), List.of()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PACKAGING_SCAN_REQUIRED"));
    }

    @Test
    void twoPackingOrdersWithDifferentPinsAreBothExpected() throws Exception {
        lokaSpec();
        UUID first = packingRun();
        send(post(SPECS + "/" + spec + "/versions"), admin, PackagingFixtures.versionBody(LOKA_CONTENT)).andExpect(status().isCreated());
        approve(spec, 2);
        UUID second = packingRun();
        makeFg(first, "FG-TWO");
        UUID lot = makeFg(second, "FG-TWO");
        assertThat(port.facts(lot, List.of(), List.of()).expected()).extracting(PackMatchPort.Art::versionNo).containsExactlyInAnyOrder(1, 2);
    }

    @Test
    void aChangeTheCheckDidNotSeeMakesItStaleWhateverTheClocksSay() throws Exception {
        lokaSpec();
        UUID film1 = filmRoll("FILM-CK1"), film2 = filmRoll("FILM-CK2");
        UUID wo = packingRun();
        move(wo, "issues", film1, "0.3");
        UUID lot = makeFg(wo, "FG-CK");
        check(admin, fa, lot, List.of(), List.of("FILM-CK1")).andExpect(status().isCreated());
        // As when the issue's transaction began before the check was stamped, or the application clock runs ahead.
        tx.executeWithoutResult(t -> {
            jdbc.execute("set local session_replication_role = replica"); // the check row is append-only
            jdbc.update("update pack.pack_check set created_at = created_at + interval '1 hour' where lot_id = ?", lot);
        });
        move(wo, "issues", film2, "0.3");
        refusedRelease(checker, lot, "PACK_CHECK_STALE");
    }

    @Test
    void outputThatRacesAReleaseStillEndsInQuarantine() throws Exception {
        lokaSpec();
        UUID wo = packingRun();
        UUID lot = makeFg(wo, "FG-RACE");
        var released = new java.util.concurrent.CountDownLatch(1);
        var releasing = java.util.concurrent.CompletableFuture.runAsync(() -> tx.executeWithoutResult(t -> {
            jdbc.queryForList("select id from inv.lot where id = ? for update", lot);
            jdbc.update("update inv.lot set status = 'AVAILABLE' where id = ?", lot);
            released.countDown();
            jdbc.execute("select pg_sleep(3)");
        }));
        assertThat(released.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        makeFg(wo, "FG-RACE");
        releasing.get(20, java.util.concurrent.TimeUnit.SECONDS);
        assertThat(lotStatus(lot)).isEqualTo("QUARANTINE");
    }

    @Test
    void aProductWithPackagingArtMustBeLotTracked() throws Exception {
        lokaSpec();
        approvedBomOf(fg, film);
        packingReady = true;
        jdbc.update("update item.item set is_lot_tracked = false where id = ?", fg);
        release(createWo(fg), "").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PACKAGING_ITEM_NOT_LOT_TRACKED"));
    }
}
