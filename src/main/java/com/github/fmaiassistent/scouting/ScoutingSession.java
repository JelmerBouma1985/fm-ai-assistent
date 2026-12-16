package com.github.fmaiassistent.scouting;

import com.github.fmaiassistent.memory.ScoutingReportLayout;
import java.io.IOException;

/** Platform transport for the same verified FM window-thread transaction. */
public interface ScoutingSession extends AutoCloseable {
    long base();
    ScoutingReportLayout layout();
    long[] execute(long[] state) throws IOException;
    @Override void close();
}
