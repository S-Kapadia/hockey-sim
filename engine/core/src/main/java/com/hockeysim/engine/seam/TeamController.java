package com.hockeysim.engine.seam;

public interface TeamController {
    LineAssignment chooseLines(TeamView view);

    CallupDecision chooseCallups(TeamView view);

    TradeOutcome respondToTrade(TeamView view, TradeProposal proposal);

    SigningDecision chooseSignings(TeamView view);

    DraftPickDecision chooseDraftPick(TeamView view);
}
