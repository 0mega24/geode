package geodeagent;

import java.lang.instrument.Instrumentation;

/**
 * Java gives the tool that changes loaded classes only to a jar named at the start. Only for
 * building.
 */
public final class Agent {
    public static Instrumentation tool;

    private Agent() {}

    public static void premain(String args, Instrumentation given) {
        tool = given;
    }
}
