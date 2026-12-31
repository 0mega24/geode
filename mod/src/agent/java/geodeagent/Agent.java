package geodeagent;

import java.lang.instrument.Instrumentation;

/**
 * Java gives the tool that changes loaded classes only to the jar of an agent. Only for building.
 */
public final class Agent {
    public static Instrumentation tool;

    private Agent() {}

    public static void agentmain(String args, Instrumentation given) {
        tool = given;
    }
}
