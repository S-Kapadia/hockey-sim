package com.hockeysim.engine.seam;

public sealed interface TradeOutcome permits TradeOutcome.Accepted, TradeOutcome.Rejected, TradeOutcome.Countered {
    record Accepted(TradeProposal proposal) implements TradeOutcome {}

    record Rejected(TradeProposal proposal, String reason) implements TradeOutcome {}

    record Countered(TradeProposal original, TradeProposal counter) implements TradeOutcome {}
}
