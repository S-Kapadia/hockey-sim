package com.hockeysim.engine.storage;

import com.hockeysim.engine.model.GeneratedPlayer;
import com.hockeysim.engine.params.CompositeWeightsParams;
import com.hockeysim.engine.params.OvrWeightsParams;
import java.util.Optional;

public interface PlayerRepository {
    long save(GeneratedPlayer player, int season, CompositeWeightsParams compositeWeights, OvrWeightsParams ovrWeights);
    Optional<PlayerProfileRecord> findProfile(long playerId, int season);
}
