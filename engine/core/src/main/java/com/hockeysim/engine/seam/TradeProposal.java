package com.hockeysim.engine.seam;

import java.util.List;

public record TradeProposal(long fromTeamId, long toTeamId, List<AssetRef> offered, List<AssetRef> requested) {}
