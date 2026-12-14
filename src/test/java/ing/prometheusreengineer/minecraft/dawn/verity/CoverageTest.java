package ing.prometheusreengineer.minecraft.dawn.verity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoverageTest {
    /** Surefire runs the tests with JaCoCo's agent (jacoco-maven-plugin), so this reaches it the way a game does. */
    @Test
    void writesTheAgentsDataWhenThereIsOne() {
        boolean agent;
        try {
            Class.forName("org.jacoco.agent.rt.RT", false, ClassLoader.getSystemClassLoader());
            agent = true;
        } catch (ClassNotFoundException e) {
            agent = false;
        }
        assertEquals(agent, Coverage.dump());
    }
}
