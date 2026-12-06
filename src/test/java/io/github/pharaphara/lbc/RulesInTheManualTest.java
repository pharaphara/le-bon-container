package io.github.pharaphara.lbc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.pharaphara.lbc.render.View;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rules live in the text an assistant actually reads, and stay there.
 *
 * <p>Nothing in a program can stop an assistant saying something untrue to a
 * seller. The only defence is where the rule is written, so the rule is in the tool
 * descriptions, in the server instructions, and in the footer of every conversation
 * that gets read. This test is what stops any of those going missing in a tidy-up,
 * because the day one of them does, nothing fails and nobody notices.
 */
class RulesInTheManualTest {

    private static final Path TOOLS =
            Path.of("src/main/java/io/github/pharaphara/lbc/mcp/Tools.java");
    private static final Path INSTRUCTIONS = Path.of("src/main/resources/application.yaml");

    private static String read(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    /** One tool's description, which is the manual for that tool. */
    private static String description(String tools, String name) {
        int at = tools.indexOf("name = \"" + name + "\"");
        assertTrue(at > 0, "there is no tool called " + name);
        int end = tools.indexOf("\"\"\")", at);
        assertTrue(end > at, name + " has no description block");
        return tools.substring(at, end);
    }

    @Test
    void theNoFalseFactsRuleIsInEverythingThatWrites() throws IOException {
        String tools = read(TOOLS);
        for (String name : List.of("reply", "contact")) {
            String d = description(tools, name).toLowerCase();
            assertTrue(d.contains("never state a fact that is not true"),
                    name + " no longer carries the rule, which is the only place it lives");
            assertTrue(d.contains("photos"),
                    name + " no longer says what may be cited");
        }
    }

    @Test
    void readingAConversationRepeatsIt() throws IOException {
        // A description is read once and scrolls out of the window. A conversation is
        // read again at every turn, which is why the rule is also in the output.
        assertTrue(View.ONLY_WHAT_THEY_WROTE.toLowerCase().contains("wrote to you"));
        assertTrue(description(read(TOOLS), "thread").toLowerCase().contains("facts"));
    }

    @Test
    void theDepthNotBreadthRuleIsOnTheToolThatOpensConversations() throws IOException {
        String contact = description(read(TOOLS), "contact").toLowerCase();
        assertTrue(contact.contains("spam"), "it has to name what the cap is for");
        assertTrue(contact.contains("negotiation"), "and what it is protecting");
        assertTrue(contact.contains("cannot be undone"),
                "the irreversible thing has to be said first and plainly");
        assertTrue(contact.contains("several people at once"),
                "the promise in the README has to be in the tool as well");
    }

    @Test
    void theSendProtocolIsExplainedWhereItIsUsed() throws IOException {
        String reply = description(read(TOOLS), "reply").toLowerCase();
        assertTrue(reply.contains("by its accessible name"),
                "the measured fix has to be in the manual, not only in a comment");
        assertTrue(reply.contains("re-read"), "and the reason seen exists");
        assertTrue(reply.contains("unconfirmed"), "and what to do when it is unclear");
    }

    @Test
    void theServerInstructionsCarryTheSameRules() throws IOException {
        String yaml = read(INSTRUCTIONS).toLowerCase();
        assertTrue(yaml.contains("never state a fact that is not true"));
        assertTrue(yaml.contains("unknown_structure"),
                "an unreadable mailbox must not be reported as an empty one, and the"
                        + " instructions are where an assistant reads that");
    }

    @Test
    void theEmptyAndUnreadableDistinctionIsInTheManualToo() throws IOException {
        String threads = description(read(TOOLS), "threads").toLowerCase();
        assertTrue(threads.contains("inbox_empty"));
        assertTrue(threads.contains("unknown_structure"));
        assertTrue(threads.contains("never present"),
                "it has to say outright not to report one as the other");
    }
}
