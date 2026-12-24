package com.sbn.packaging;

import static com.sbn.packaging.PackagingFixtures.LOKA_CONTENT;
import static com.sbn.packaging.PackagingFixtures.LOKA_EXPORT_CONTENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.platform.packaging.PackMatchPort;
import com.sbn.platform.web.BusinessRuleException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/** The match gate: what a packing run should carry, what is on the line, and whether the lot may be released. */
@Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class PackagingMatchIT extends PackingRunFixtures {

    @Autowired PackMatchPort port;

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
    void lastLineChangeMovesWithOutputAndIssue() throws Exception {
        lokaSpec();
        UUID roll = filmRoll("FILM-T");
        UUID wo = packingRun();
        UUID lot = makeFg(wo, "FG-TIME");
        var first = port.lastLineChange(lot).orElseThrow();
        move(wo, "issues", roll, "0.3");
        var second = port.lastLineChange(lot).orElseThrow();
        assertThat(second).isAfter(first);
        makeFg(wo, "FG-TIME");
        assertThat(port.lastLineChange(lot).orElseThrow()).isAfter(second);
    }
}
