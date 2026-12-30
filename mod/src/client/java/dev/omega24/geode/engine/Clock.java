package dev.omega24.geode.engine;

import java.util.function.LongSupplier;

/**
 * The date in milliseconds for all of Geode: that of the PC. Only a test that runs faster puts its
 * own here.
 */
public final class Clock {
    public static volatile LongSupplier date = System::currentTimeMillis;

    private Clock() {}
}
