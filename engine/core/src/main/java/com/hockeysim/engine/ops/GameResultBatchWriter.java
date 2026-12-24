package com.hockeysim.engine.ops;

import com.hockeysim.engine.sim.GameResult;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

@FunctionalInterface
public interface GameResultBatchWriter {
    void writeBatch(List<GameResult> results);

    default List<GameResult> runDate(Runnable beforeGames, Supplier<List<GameResult>> simulate,
            Consumer<List<GameResult>> afterGames) {
        beforeGames.run();
        List<GameResult> results = List.copyOf(simulate.get());
        writeBatch(results);
        afterGames.accept(results);
        return results;
    }

    default double persistenceSeconds() { return 0; }
}
