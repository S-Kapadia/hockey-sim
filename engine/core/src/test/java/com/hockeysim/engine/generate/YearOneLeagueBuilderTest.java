package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.MigrationRunner;
import com.hockeysim.engine.storage.Migrations;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YearOneLeagueBuilderTest {
    private record ProspectCeiling(long seed, int pick, int ovr, int projection, double ceiling) {}


    @Test
    void buildsThirtyTwoTeamsAndTheRightTopLevelCounts(@TempDir Path tempDir) throws Exception {
        Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        RngStreams rngStreams = new RngStreams(99L);

        try (Connection connection = Database.open(tempDir.resolve("league.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);

            var summary = YearOneLeagueBuilder.build(connection, params, 2026, rngStreams);

            assertEquals(32, summary.teamCount());
            assertEquals(params.faPool().skaterCount() + params.faPool().goalieCount(), summary.faPoolCount());
            // params/authored/rivalries.toml has 32 [[rivalry]] entries, not 28 --
            // verified directly against the authored source file.
            assertEquals(32, summary.rivalryCount());
            try (Statement statement = connection.createStatement();
                    ResultSet rs = statement.executeQuery("""
                        SELECT COUNT(*)
                        FROM players p
                        LEFT JOIN prospect_pool pp ON pp.player_id = p.id
                        LEFT JOIN roster_slots roster ON roster.player_id = p.id
                        LEFT JOIN skater_ratings sr ON sr.player_id = p.id AND sr.season = 2026
                        LEFT JOIN goalie_ratings gr ON gr.player_id = p.id AND gr.season = 2026
                        WHERE pp.player_id IS NULL AND roster.player_id IS NULL
                          AND p.birth_date <= '2003-10-01'
                          AND ((p.primary_position = 'G' AND gr.ovr < 45)
                            OR (p.primary_position <> 'G' AND sr.ovr < 40))
                        """)) {
                rs.next();
                assertEquals(0, rs.getInt(1), "age-23+ free agents must meet the OVR floor");
            }
        }
    }

    @Test
    void twentySeedProspectCeilingsRetainFatTailAndTrackProjection(@TempDir Path tempDir) throws Exception {
        Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        List<ProspectCeiling> draftedSkaters = new ArrayList<>();
        long equalCurrentCeilings = 0;
        int[][] ranges = {{1, 3}, {4, 10}, {11, 32}, {33, 64}, {65, 160}, {161, 224}};
        for (long seed = 1; seed <= 20; seed++) {
            var rng = new java.util.SplittableRandom(seed);
            for (int pick = 1; pick <= 224; pick++) {
                var prospect = ProspectOvrSampler.sample(pick, 18, false, rng, params.draftAgeTargets());
                int o = prospect.currentOvr();
                var ratings = new com.hockeysim.engine.model.SkaterRatings(o,o,o,o,o,o,o,o,o,o,o,o,o,o,o,o,o,o,o,o,o,o,o,o);
                var ceiling = CeilingsSampler.forSkaterWithProjectedPotential(
                    ratings, 18, o, prospect.projectedPotentialOvr(), prospect.ceilingSpreadSd(), rng);
                double hidden = (ceiling.skating() + ceiling.puckSkills() + ceiling.playmaking() + ceiling.shooting()
                    + ceiling.hockeySense() + ceiling.defending() + ceiling.physical() + ceiling.faceoffs()) / 8.0;
                equalCurrentCeilings += java.util.stream.IntStream.of(ceiling.skating(), ceiling.puckSkills(),
                    ceiling.playmaking(), ceiling.shooting(), ceiling.hockeySense(), ceiling.defending(),
                    ceiling.physical(), ceiling.faceoffs()).filter(value -> value == o).count();
                draftedSkaters.add(new ProspectCeiling(seed, pick, o, prospect.projectedPotentialOvr(), hidden));
            }
        }
        String[] labels = {"top 3", "picks 4-10", "late 1st", "round 2", "rounds 3-5", "rounds 6-7"};
        for (int i = 0; i < ranges.length; i++) {
            int low = ranges[i][0], high = ranges[i][1];
            List<ProspectCeiling> slot = draftedSkaters.stream()
                .filter(p -> p.pick() >= low && p.pick() <= high).toList();
            double projectionMedian = median(slot.stream().map(ProspectCeiling::projection).toList());
            double ceilingMedian = median(slot.stream().map(ProspectCeiling::ceiling).toList());
            long highCeilingCount = slot.stream().filter(p -> p.ceiling() >= 85).count();
            System.out.printf("20-seed,%s,%d,%.1f,%.1f,%.1f,%d%n", labels[i], slot.size(),
                median(slot.stream().map(ProspectCeiling::ovr).toList()), projectionMedian, ceilingMedian,
                highCeilingCount);
            if (i == 1 || i == 2) {
                System.out.printf("20-seed-shares,%s,ge80=%.4f,lt75=%.4f%n", labels[i],
                    slot.stream().filter(p -> p.ceiling() >= 80).count() / (double) slot.size(),
                    slot.stream().filter(p -> p.ceiling() < 75).count() / (double) slot.size());
            }
            if (i <= 2) {
                assertTrue(Math.abs(ceilingMedian - projectionMedian) <= 3.0,
                    labels[i] + " round-one ceiling median should track projection median; got " + ceilingMedian
                        + " vs " + projectionMedian);
            } else {
                double offset = ceilingMedian - projectionMedian;
                assertTrue(offset >= -4.5 && offset <= -1.5,
                    labels[i] + " ceiling median should sit 2-4 below projection; offset=" + offset);
            }
            if (i == 0) {
                double atLeast80 = slot.stream().filter(p -> p.ceiling() >= 80).count() / (double) slot.size();
                double bustRate = slot.stream().filter(p -> p.ceiling() < 75).count() / (double) slot.size();
                System.out.printf("top3-ceiling80=%d/%d,bust-under75=%d/%d%n",
                    slot.stream().filter(p -> p.ceiling() >= 80).count(), slot.size(),
                    slot.stream().filter(p -> p.ceiling() < 75).count(), slot.size());
                assertTrue(ceilingMedian >= 85 && ceilingMedian <= 90, "top-3 median was " + ceilingMedian);
                assertTrue(atLeast80 >= 0.75 && atLeast80 <= 0.90, "top-3 >=80 share was " + atLeast80);
                assertTrue(bustRate >= 0.05 && bustRate <= 0.10, "top-3 bust rate was " + bustRate);
            }
        }
        List<ProspectCeiling> topThree = draftedSkaters.stream().filter(p -> p.pick() <= 3).toList();
        List<ProspectCeiling> picksFourToTen = draftedSkaters.stream()
            .filter(p -> p.pick() >= 4 && p.pick() <= 10).toList();
        long topThreeBustCount = topThree.stream().filter(p -> p.ceiling() < 75).count();
        long picksFourToTenBustCount = picksFourToTen.stream().filter(p -> p.ceiling() < 75).count();
        System.out.printf("busts-under75,top3=%d/%d,picks4-10=%d/%d%n",
            topThreeBustCount, topThree.size(), picksFourToTenBustCount, picksFourToTen.size());
        assertTrue(picksFourToTenBustCount / (double) picksFourToTen.size()
            > topThreeBustCount / (double) topThree.size(),
            "picks 4-10 should have more busts than top 3");
        List<ProspectCeiling> roundsThreeToSeven = draftedSkaters.stream()
            .filter(p -> p.pick() >= 65).toList();
        double[] tailRates = {0.07, 0.015, 0.008, 0.0};
        double[] tailMax = {0.14, 0.05, 0.03, 0.015};
        int[] thresholds = {70, 80, 85, 90};
        for (int i = 0; i < thresholds.length; i++) {
            int threshold = thresholds[i];
            long count = roundsThreeToSeven.stream().filter(p -> p.ceiling() >= threshold).count();
            double rate = count / (double) roundsThreeToSeven.size();
            System.out.printf("rounds3-7-ge%d,%d/%d,%.4f%n", threshold, count,
                roundsThreeToSeven.size(), rate);
            assertTrue(rate >= tailRates[i] && rate <= tailMax[i],
                "rounds 3-7 ceiling >=" + threshold + " rate was " + rate);
        }
        long extremeCeilings = draftedSkaters.stream().filter(p -> p.ceiling() >= 95).count();
        for (long seed = 1; seed <= 20; seed++) {
            long sampleSeed = seed;
            long ge99 = draftedSkaters.stream()
                .filter(p -> p.seed() == sampleSeed && p.ceiling() >= 99).count();
            System.out.printf("seed-ceiling-ge99,%d,%d%n", seed, ge99);
        }
        long topTenExtremeCeilings = draftedSkaters.stream()
            .filter(p -> p.pick() <= 10 && p.ceiling() >= 95).count();
        System.out.printf("ceiling-ge95,%d/%d%n", extremeCeilings, draftedSkaters.size());
        System.out.printf("ceiling-ge95-top10,%d/%d%n", topTenExtremeCeilings, extremeCeilings);
        assertTrue(extremeCeilings / (double) draftedSkaters.size() < 0.02,
            "ceilings >=95 should remain rare; rate=" + extremeCeilings / (double) draftedSkaters.size());
        assertTrue(topTenExtremeCeilings >= extremeCeilings / 2,
            "ceilings >=95 should be concentrated in top-10 picks");
        assertTrue(equalCurrentCeilings < draftedSkaters.size() * 8L / 100,
            "ceilings equal to current ratings should remain rare; count=" + equalCurrentCeilings);
        System.out.printf("equal-current-ceilings=%d/%d%n", equalCurrentCeilings, draftedSkaters.size() * 8L);
    }

    private static double median(List<? extends Number> values) {
        List<Double> sorted = values.stream().map(Number::doubleValue).sorted().toList();
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 0
            ? (sorted.get(middle - 1) + sorted.get(middle)) / 2.0
            : sorted.get(middle);
    }
}
