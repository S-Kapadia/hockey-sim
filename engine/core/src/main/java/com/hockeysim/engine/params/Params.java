package com.hockeysim.engine.params;

public record Params(
        LeagueRulesParams leagueRules,
        BaseRatesParams baseRates,
        ArchetypeShapesParams archetypeShapes,
        CompositeWeightsParams compositeWeights,
        OvrWeightsParams ovrWeights,
        TraitsParams traits,
        JerseyNumbersParams jerseyNumbers,
        RivalriesParams rivalries,
        DraftValueProxyParams draftValueProxy,
        FaPoolParams faPool,
        SizeSpreadParams sizeSpread,
        ArchetypeSharesParams archetypeShares,
        TendencyTiltsParams tendencyTilts,
        DraftAgeTargetsParams draftAgeTargets,
        DemographicsParams demographics,
        ConferenceDivisionsParams conferenceDivisions,
        ParodyNamesParams parodyNames,
        RosterTemplatesParams rosterTemplates,
        ProspectPoolsParams prospectPools,
        RealPlayerNamesParams realPlayerNames,
        ParamsVersion version) {}
