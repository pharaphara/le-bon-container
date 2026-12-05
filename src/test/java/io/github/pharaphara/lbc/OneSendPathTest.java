package io.github.pharaphara.lbc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * There is one place in this project where text is typed into a page, and that
 * place needs permission.
 *
 * <p>In the spirit of {@link NoStealthTest}: the rules that matter most are the
 * ones a later change could undo without anybody noticing, so they are held by the
 * build rather than by memory. Sending is the one thing here that cannot be taken
 * back, and two properties keep it honest.
 *
 * <p>One typing site, inside the method that takes a permit, so there is no path to
 * a composer that skips the gate. And no positional click anywhere, because a click
 * aimed by position is exactly what once landed beside a send button: the composer
 * grows with a long text and pushes the page down, and the message was typed
 * perfectly and never sent.
 */
class OneSendPathTest {

    private static final Path MESSAGES =
            Path.of("src/main/java/io/github/pharaphara/lbc/site/Messages.java");

    /** Verbs that aim a click at a place instead of at a thing. */
    private static final List<String> POSITIONAL = List.of(
            "\\.nth\\s*\\(", "\\.mouse\\s*\\(", "\\.last\\s*\\(\\s*\\)\\s*\\.click",
            "setPosition\\s*\\(", "dispatchEvent\\s*\\(\\s*['\"]click");

    private static String source(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    /** Comments may explain why something is absent. Code may not bring it back. */
    private static String code(Path p) throws IOException {
        String text = source(p);
        text = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL).matcher(text).replaceAll(" ");
        return Pattern.compile("(?m)//.*$").matcher(text).replaceAll(" ");
    }

    private static List<Path> mainSources() throws IOException {
        try (Stream<Path> all = Files.walk(Path.of("src/main/java"))) {
            return new ArrayList<>(all.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".java")).toList());
        }
    }

    @Test
    void textIsTypedInExactlyOnePlace() throws IOException {
        String code = code(MESSAGES);
        int typed = count(code, "\\.fill\\s*\\(");
        assertEquals(1, typed, "there must be exactly one place that types into a page, and"
                + " there are " + typed + ". Clearing a composer is .clear(), which is a"
                + " different verb on purpose.");
    }

    @Test
    void theOnlyTypingSiteSitsInsideTheMethodThatNeedsAPermit() throws IOException {
        String code = code(MESSAGES);
        int at = code.indexOf(".fill(");
        assertTrue(at > 0, "no typing site found at all, which means this test is broken");
        // Walk back to the enclosing method signature and read it.
        String before = code.substring(0, at);
        Matcher m = Pattern.compile("(?s)private\\s+Sent\\s+gesture\\s*\\(([^)]*)\\)")
                .matcher(before);
        String signature = null;
        while (m.find()) {
            signature = m.group(1);
        }
        assertTrue(signature != null && signature.contains("Permit"),
                "the method that types has to take a Permit, so the gate cannot be skipped."
                        + " Found: " + signature);
    }

    @Test
    void nothingAnywhereClicksAtAPositionInsteadOfAtAName() throws IOException {
        for (Path p : mainSources()) {
            String code = code(p);
            for (String pattern : POSITIONAL) {
                assertFalse(Pattern.compile(pattern).matcher(code).find(),
                        p + " aims a click by position (" + pattern + "). A positional click"
                                + " is what once landed beside a send button.");
            }
        }
    }

    @Test
    void everyButtonIsFoundByItsName() throws IOException {
        String code = code(MESSAGES);
        Matcher m = Pattern.compile("getByRole\\s*\\(\\s*AriaRole\\.BUTTON([^;]*)").matcher(code);
        int found = 0;
        while (m.find()) {
            found++;
            assertTrue(m.group(1).contains("setName"),
                    "a button was asked for without a name, which is the one way this is not"
                            + " allowed to find one: " + m.group(1));
        }
        assertTrue(found >= 2, "expected the contact button and the send button, found " + found);
    }

    @Test
    void theBoxThatIsTypedIntoIsFoundByItsNameToo() throws IOException {
        // Measured on the first dry run against the live site: the first box on a
        // conversation page is the site's own search bar. "The first thing that can
        // be typed into" would have typed a message to a seller into a search for ads.
        String code = code(MESSAGES);
        Matcher m = Pattern.compile("getByRole\\s*\\(\\s*AriaRole\\.TEXTBOX([^;]*)").matcher(code);
        int found = 0;
        while (m.find()) {
            found++;
            assertTrue(m.group(1).contains("setName"),
                    "a box was asked for without a name: " + m.group(1));
            assertFalse(m.group(1).contains(".first()"),
                    "the first of several is a position, not a name: " + m.group(1));
        }
        assertEquals(1, found, "exactly one box is looked for, the one that is typed into");
    }

    @Test
    void aSendChecksItIsOnTheRightConversationBeforeTyping() throws IOException {
        // The page has to be on the conversation asked for at the moment of typing,
        // and not merely when it was opened: whatever is on screen is what receives
        // the message.
        String body = method(code(MESSAGES), "private Sent gesture(");
        int check = body.indexOf("wrong_conversation");
        int typed = body.indexOf(".fill(");
        assertTrue(check > 0, "the check on the conversation shown is gone");
        assertTrue(check < typed, "the check has to come before anything is typed");
    }

    @Test
    void theSendMethodHasNoLoopInIt() throws IOException {
        // One click, once. A retry loop is how a duplicate happens, and a duplicate is
        // the failure a counterpart actually notices.
        //
        // Scoped to the method that clicks, and not to everything after it, because
        // confirming a send does loop: it re-reads the conversation until the count
        // moves or the budget runs out. That loop reads and never clicks, and keeping
        // the two in separate methods is what lets this test say something true.
        String body = method(code(MESSAGES), "private Sent gesture(");
        assertFalse(Pattern.compile("\\b(for|while|do)\\s*[({]").matcher(body).find(),
                "the method that sends contains a loop, and it must not: a click that can"
                        + " happen twice is how a duplicate reaches a real person");
        // Two clicks, and exactly two: one opens the contact form on an ad page, one
        // sends. Both are found by name, which the next test holds. A third would be
        // something nobody has accounted for, which is the point of pinning the count.
        assertEquals(2, count(body, "Walls\\.click\\s*\\("),
                "the sending method should click exactly twice: open the form, then send");
    }

    /** One method's body, by matching its braces. */
    private static String method(String code, String signature) {
        int at = code.indexOf(signature);
        assertTrue(at > 0, "no method called \"" + signature + "\", so this test is broken");
        int open = code.indexOf('{', at);
        int depth = 0;
        for (int i = open; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return code.substring(open, i + 1);
                }
            }
        }
        throw new AssertionError("the braces of \"" + signature + "\" do not close");
    }

    @Test
    void theScannerStillCatchesAPlantedViolation() {
        // A test that can never fail protects nothing.
        String sample = "page.getByRole(AriaRole.BUTTON).nth(3).click();";
        assertTrue(POSITIONAL.stream().anyMatch(p -> Pattern.compile(p).matcher(sample).find()),
                "the pattern list no longer catches a positional click");
    }

    private static int count(String text, String pattern) {
        Matcher m = Pattern.compile(pattern).matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }
}
