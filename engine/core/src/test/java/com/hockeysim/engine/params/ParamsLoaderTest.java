package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ParamsLoaderTest {

    @Test
    void loadsTheRealParamsDirectoryEndToEnd() {
        Path paramsDir = Path.of(System.getProperty("paramsDir"));

        Params params = ParamsLoader.load(paramsDir);

        assertEquals(32, params.leagueRules().numTeams());
        assertTrue(params.baseRates().shotAttemptsPer60().containsKey("5v4/tied"));
        assertEquals("0.1.0", params.version().version());
        assertEquals(64, params.version().sha256Hash().length());
        assertEquals(84, params.seasonSchedule().regularSeasonGames());
        assertEquals("last_tuesday_of_september", params.seasonSchedule().regularSeasonStartRule());
        assertEquals(-0.05, params.seasonSchedule().backToBackGoalieFatigueLogitShift());
    }

    @Test
    void loadingTwiceProducesTheSameHash() {
        Path paramsDir = Path.of(System.getProperty("paramsDir"));

        Params first = ParamsLoader.load(paramsDir);
        Params second = ParamsLoader.load(paramsDir);

        assertEquals(first.version().sha256Hash(), second.version().sha256Hash());
    }

    @Test
    void loadsAllE1ParamsFiles() {
        Path paramsDir = Path.of(System.getProperty("paramsDir"));

        Params params = ParamsLoader.load(paramsDir);

        assertEquals(32, params.rosterTemplates().teams().size());
        assertEquals(32, params.prospectPools().teams().size());
        assertTrue(params.realPlayerNames().fullNamesLowercase().size() > 2000);
        assertEquals(32, params.conferenceDivisions().teams().size());
        assertTrue(params.demographics().nationalityShare().containsKey("CAN"));
        assertEquals(32, params.rivalries().rivalries().size());
        assertEquals(6.0, params.sizeSpread().heightCmSd());
        assertEquals(0.060, params.gamePlay().attemptOffenceCoefficient());
        assertEquals(0.040, params.gamePlay().attemptDefenceCoefficient());
        assertEquals(0.25, params.gamePlay().matchupStrength());
        assertEquals(0.10, params.gamePlay().blockedTilt());
        assertEquals(0.12, params.gamePlay().shootoutGoalieCoefficient());
        assertEquals(0.34, params.gamePlay().defaultDefenderAttemptShare());
        assertEquals(55.0, params.gamePlay().defaultShotAttemptsPer60());
        assertEquals(5, params.gamePlay().defaultGoalRatesByDangerTier().size());
        assertTrue(params.baseRates().dangerTierShare().containsKey("5v5/other/high"));
        assertTrue(params.baseRates().goalRatePerTier().containsKey("5v5/WRIST/medium"));
        assertTrue(params.baseRates().reboundRateAfterSave().containsKey("all"));
        assertTrue(params.baseRates().assistedGoalShare().containsKey("all"));
        assertTrue(params.baseRates().faceoffZoneMix().containsKey("O"));
        assertTrue(params.baseRates().penaltiesPer60().containsKey("5v5/all"));
        assertTrue(params.baseRates().otherEventsPer60().containsKey("hit/all"));
        assertTrue(params.baseRates().emptyNetGoalRate().containsKey("all"));
    }
}
