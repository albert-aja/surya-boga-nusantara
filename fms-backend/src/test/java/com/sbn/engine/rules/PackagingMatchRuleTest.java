package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.Flag;
import com.sbn.engine.rules.PackagingMatchInput.LoadedArt;
import com.sbn.engine.rules.PackagingMatchInput.PackArt;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PackagingMatchRuleTest {

    private final PackagingMatchRule rule = new PackagingMatchRule();
    private static final PackArt PINNED = art("s1", "v1", "Loka", "BALADO", "item-30g", "DOMESTIC_ID", "TNG");

    private static PackArt art(String spec, String version, String brand, String flavor, String item, String market, String plant) {
        return new PackArt(spec, version, 1, brand, flavor, item, "CODE-" + item, market, plant);
    }

    private static LoadedArt roll(PackArt art) {
        return new LoadedArt("FILM-1", art, true);
    }

    private List<String> flags(List<PackArt> expected, LoadedArt... loaded) {
        return rule.evaluate(new PackagingMatchInput(expected, Arrays.asList(loaded)), Map.of()).flags().stream().map(Flag::code).toList();
    }

    @Test
    void sameArtVerifies() {
        assertThat(flags(List.of(PINNED), roll(PINNED))).containsExactly("PACKAGING_MATCH_VERIFIED");
    }

    @ParameterizedTest
    @CsvSource({
            "s2,v9,Velo,BALADO,item-30g,DOMESTIC_ID,TNG,FLAVOR_MISMATCH",
            "s2,v9,Loka,SPICY,item-30g,DOMESTIC_ID,TNG,FLAVOR_MISMATCH",
            "s2,v9,Loka,BALADO,item-60g,DOMESTIC_ID,TNG,PACK_SIZE_MISMATCH",
            "s2,v9,Loka,BALADO,item-30g,EXPORT_SG,TNG,MARKET_MISMATCH",
            "s1,v1,Loka,BALADO,item-30g,DOMESTIC_ID,NGW,PLANT_MISMATCH",
            "s1,v0,Loka,BALADO,item-30g,DOMESTIC_ID,TNG,SPEC_VERSION_OLD"})
    void eachDifferenceHasItsReason(String spec, String version, String brand, String flavor, String item, String market, String plant,
                                    String reason) {
        assertThat(flags(List.of(PINNED), roll(art(spec, version, brand, flavor, item, market, plant))))
                .containsExactly("PACKAGING_MISMATCH_BLOCK", reason);
    }

    @Test
    void severalDifferencesAreAllReportedOnce() {
        PackArt wrong = art("s2", "v9", "Loka", "SPICY", "item-60g", "EXPORT_SG", "NGW");
        assertThat(flags(List.of(PINNED), roll(wrong), roll(wrong))).containsExactly("PACKAGING_MISMATCH_BLOCK",
                "FLAVOR_MISMATCH", "PACK_SIZE_MISMATCH", "MARKET_MISMATCH", "PLANT_MISMATCH");
    }

    @Test
    void everyFlagOfAMismatchBlocks() {
        var result = rule.evaluate(new PackagingMatchInput(List.of(PINNED), List.of(new LoadedArt("X", null, false))), Map.of());
        assertThat(result.flags()).allMatch(f -> f.severity() == com.sbn.engine.core.Severity.BLOCK);
        assertThat(result.flags()).extracting(Flag::code)
                .containsExactly("PACKAGING_MISMATCH_BLOCK", "NO_ART_RECORDED", "LOT_NOT_ISSUED_TO_WO");
    }

    @Test
    void aRightRollThatWasNeverIssuedBlocks() {
        assertThat(flags(List.of(PINNED), new LoadedArt("FILM-2", PINNED, false)))
                .containsExactly("PACKAGING_MISMATCH_BLOCK", "LOT_NOT_ISSUED_TO_WO");
    }

    @Test
    void noExpectedArtIsNoSpecPinned() {
        assertThat(flags(List.of(), roll(PINNED))).containsExactly("PACKAGING_MISMATCH_BLOCK", "NO_SPEC_PINNED");
    }

    @Test
    void matchingAnyOfTwoPinsVerifies() {
        PackArt other = art("s1", "v2", "Loka", "BALADO", "item-30g", "DOMESTIC_ID", "TNG");
        assertThat(flags(List.of(PINNED, other), roll(other))).containsExactly("PACKAGING_MATCH_VERIFIED");
    }

    @Test
    void nothingLoadedIsRejected() {
        assertThatThrownBy(() -> flags(List.of(PINNED))).isInstanceOf(IllegalArgumentException.class);
    }
}
