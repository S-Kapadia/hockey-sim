package com.hockeysim.engine.ops;

import com.hockeysim.engine.sim.GameResult;
import java.util.List;

@FunctionalInterface
public interface GameResultBatchWriter {
    void writeBatch(List<GameResult> results);
}
