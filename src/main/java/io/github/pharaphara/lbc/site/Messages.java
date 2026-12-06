package io.github.pharaphara.lbc.site;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.WaitUntilState;
import io.github.pharaphara.lbc.Json;
import io.github.pharaphara.lbc.LbcException;
import io.github.pharaphara.lbc.browser.Browser;
import io.github.pharaphara.lbc.config.LbcProperties;
import io.github.pharaphara.lbc.render.Text;
import org.springframework.stereotype.Component;

/**
 * Reading a mailbox, and sending exactly one message at a time.
 *
 * <p>Everything here goes through the one browser lock, like every other page this
 * tool touches, so nothing can navigate the tab halfway through a gesture. And
 * there is one way in, deliberately: the page is read and the composer is typed
 * into, as a person would. No endpoint is called from here. What the page was sent
 * for itself is read, which is where a mailbox drawn in the browser keeps its
 * conversations, and nothing is ever asked of the site that the page did not ask.
 *
 * <p>Measured against the live site on 5 December 2026, end to end: the mailbox,
 * two conversations checked message for message against a journal kept by hand,
 * and one real message, sent to the account's own owner and confirmed by count.
 * That pass contradicted four things this file had assumed, each of which would
 * have been a wrong answer rather than an error. The mailbox was at another
 * address. Its conversations were not in the page. The first box on a conversation
 * page was the site's search bar, not the composer. And the conversation on disk
 * came out one message longer than the real one after the first send. What it did
 * not measure is said where it applies, below.
 *
 * <p>The send is the only thing in this whole tool that cannot be undone, and it is
 * built from four failures that were paid for on a real negotiation in September
 * 2026.
 *
 * <ol>
 *   <li>A second process attaching to the same browser timed out at twenty seconds
 *       and then at ninety. So there is no second process: this talks to the
 *       browser the application already holds.</li>
 *   <li>A click aimed at a button by its position landed beside it, because the
 *       composer grows with a long text and pushes the page down. The message was
 *       typed perfectly and nothing was sent. So the button is found by its
 *       accessible name, never by an index.</li>
 *   <li>Which is why a send is not a send until a re-read confirms it. Counting the
 *       messages before and after is the only thing that actually knows.</li>
 *   <li>And the expensive failure is not the one that fails. It is sending twice:
 *       the counterpart reads eagerness, and that cannot be taken back. Every
 *       confirmed send in that journal is noted "one copy only", and so is this.</li>
 * </ol>
 */
@Component
public class Messages {

    // ------------------------------------------------------------------ what the site calls things

    /*
     * The addresses and the names this depends on, gathered in one place so that the
     * day the site changes one, there is one place to look. Each says how it is
     * known. Every reader below reports what it actually saw when it does not
     * recognise a page, addresses and names included, which is what makes finding the
     * new value a matter of one call.
     */

    /**
     * The mailbox. Measured on 5 December 2026, on a signed-in session, by reading
     * where the site's own "Messages" link points.
     *
     * <p>Worth saying how it was found, because the first value written here was
     * {@code /messagerie}, which is what the word would be and what the site does
     * not use: it answers 404. That was an assumption standing in a block whose
     * whole purpose was to hold measurements, and it cost the first live call.
     */
    static final String MAILBOX_URL = "https://www.leboncoin.fr/messages";

    /** One conversation, by the site's own id. Measured the same day, on two. */
    static final String CONVERSATION_URL = MAILBOX_URL + "/id/";

    /** An ad's own page. Measured: it opens, for an ad still on sale. */
    static final String AD_URL = "https://www.leboncoin.fr/vi/";

    /**
     * What the button that opens a first message is called. The first name is
     * measured, on a live ad, without clicking it.
     *
     * <p>NOT measured: what that button opens. Clicking it on a stranger's ad was
     * outside what the person running the measurement had agreed to, so the form
     * behind it has only ever been seen by a human, in September 2026. A first
     * contact therefore goes as far as the button with certainty and is honest
     * about the rest: if the box or the send button behind it is not named as
     * expected, it types nothing and says what it found.
     */
    static final List<String> CONTACT_NAMES = List.of(
            "Contacter", "Envoyer un message", "Message", "Contacter le vendeur");

    /** How long to wait between two re-reads while confirming. */
    private static final long RECHECK_MS = 1_500;

    // ------------------------------------------------------------------ the answers

    /**
     * Permission to make one gesture.
     *
     * <p>The only way to get one is {@link #permit}, and {@link #send} cannot be
     * called without one. That is what makes the read level structurally unable to
     * send rather than merely discouraged from it: there is no path to the composer
     * that does not pass through the gate, and a test keeps it that way.
     */
    public record Permit(String kind, String autonomy) {
    }

    /**
     * What a page offered to type into and to click.
     *
     * @param holds what the first box currently contains, which is how a send
     *              checks that the text landed before it clicks anything
     */
    public record Composer(boolean found, String box, String button, String holds,
                           List<String> boxes, List<String> buttons) {
    }

    /** Where a re-read left things. */
    public record Confirmation(String state, int before, int after, String note) {
    }

    /** One attempt, and what became of it. */
    /**
     * One attempt, and what became of it.
     *
     * @param now the conversation as the site returned it after the click, when it
     *            could be read. This is what gets stored, and nothing else: the
     *            first live send kept a copy of its own message as well, which the
     *            site's copy did not replace, and the conversation on disk was one
     *            message longer than the real one from then on.
     */
    public record Sent(String state, int before, int after, long tookMs, String note,
                       List<String> names, List<Shapes.Msg> now) {

        public Sent(String state, int before, int after, long tookMs, String note,
                    List<String> names) {
            this(state, before, after, tookMs, note, names, List.of());
        }

        public boolean ok() {
            return "ok".equals(state);
        }
    }

    /**
     * A reading, where it was read from, and what the page exposed on the way.
     *
     * @param source in words, because "which of the two did it come from" is the
     *               first thing anybody asks when a reading looks wrong
     * @param heard  the answers the page received for itself, kept so that a page
     *               nobody recognised can still be described
     */
    public record Read(Shapes.Reading reading, String source, Map<String, Object> props,
                       int pruned, List<Browser.Heard> heard, String ears) {
    }

    /** What was recognised, and in which of the places it was looked for. */
    public record Choice(Shapes.Reading reading, String source) {
    }

    /** The page's own data and what it was sent, before anything is made of them. */
    private record Raw(Map<String, Object> props, int pruned, List<Browser.Heard> heard,
                       String ears) {
    }

    private final Browser browser;
    private final LbcProperties props;

    public Messages(Browser browser, LbcProperties props) {
        this.browser = browser;
        this.props = props;
    }

    // ------------------------------------------------------------------ the gate

    /**
     * The only maker of a permit.
     *
     * <p>An unknown level throws rather than falling through to something
     * permissive. A setting nobody recognises must never be the one that opens the
     * door.
     */
    public static Permit permit(String autonomy, String kind) {
        String level = autonomy == null ? "" : autonomy.trim().toLowerCase(Locale.ROOT);
        boolean known = List.of("read", "reply", "full").contains(level);
        if (!known) {
            throw new LbcException(LbcException.Kind.AUTONOMY,
                    "autonomy is set to \"" + autonomy + "\", which is not a level",
                    "it is read, reply or full. Nothing is sent until it says one of those.");
        }
        if ("read".equals(level)) {
            throw new LbcException(LbcException.Kind.AUTONOMY,
                    "autonomy is \"read\", so nothing is sent",
                    "reading works as usual. Set lbc.autonomy to reply to answer in a"
                            + " conversation that exists, or full to open one as well.");
        }
        if ("contact".equals(kind) && "reply".equals(level)) {
            throw new LbcException(LbcException.Kind.AUTONOMY,
                    "autonomy is \"reply\", so a new conversation is not opened",
                    "replying in the conversations that already exist works. Opening one"
                            + " means writing to somebody who has not written to you, which"
                            + " is what full is for.");
        }
        return new Permit(kind, level);
    }

    // ------------------------------------------------------------------ reading

    /** The mailbox, read from what the page carries or from what it was sent. */
    public Read inbox() {
        return listening(page -> {
            park(page, MAILBOX_URL);
            return recognise(read(page), true, null);
        });
    }

    /**
     * One conversation.
     *
     * @param id the site's own id for it, so that a page carrying several
     *           conversations is read for the right one
     */
    public Read thread(String url, String id) {
        return listening(page -> {
            park(page, url);
            return recognise(read(page), false, id);
        });
    }

    /** What a page offers to type into. Reads only, types nothing. */
    public Composer probe(String url) {
        return listening(page -> {
            park(page, url);
            return composer(page);
        });
    }

    /**
     * One lock, the ears closed again whatever happens inside, and the tab put down.
     *
     * <p>Put down, because a mailbox page left open keeps asking the site whether
     * anything is new, every few seconds, for as long as it stays open. Measured on
     * the day: a tab left on the mailbox after a reading, then restored by the
     * browser at every restart, until there were three of them asking at once from
     * an address shared with everything else in the house. Once the question is
     * answered, the tab goes back to an empty page.
     *
     * <p>Except in the two cases where a person has to look. A wall, or anything
     * else that stopped the work, stays on screen, because that is what the viewer
     * is for. And a send that could not be confirmed stays on screen, because "look
     * at the conversation with your own eyes" is the advice that goes with it.
     */
    private <T> T listening(java.util.function.Function<Page, T> work) {
        return browser.with(page -> {
            boolean answered = false;
            boolean somebodyShouldLook = false;
            try {
                T out = work.apply(page);
                answered = true;
                somebodyShouldLook = out instanceof Sent s
                        && ("unconfirmed".equals(s.state()) || "duplicate".equals(s.state()));
                return out;
            } finally {
                browser.stopListening();
                if (answered && !somebodyShouldLook) {
                    rest(page);
                }
            }
        });
    }

    private void rest(Page page) {
        try {
            browser.moved();
            page.navigate("about:blank");
        } catch (RuntimeException ignored) {
            // A tab that would not go blank is still a tab, and the answer is in hand.
        }
    }

    private Raw read(Page page) {
        Map<String, Object> raw = Json.map(page.evaluate(Js.NEXT_DATA));
        Double pruned = io.github.pharaphara.lbc.store.Ads.num(raw.get("pruned"));
        Map<String, Object> pp = raw.get("props") == null ? Map.of() : Json.map(raw.get("props"));
        List<Browser.Heard> heard = browser.heard();
        return new Raw(pp, pruned == null ? 0 : pruned.intValue(), heard, browser.listened());
    }

    private Read recognise(Raw raw, boolean inbox, String id) {
        Choice choice = choose(raw.props(), raw.heard(), inbox, id);
        return new Read(choice.reading(), choice.source(), raw.props(), raw.pruned(),
                raw.heard(), raw.ears());
    }

    /**
     * Look in the page's own data, then in what the page was sent.
     *
     * <p>Two places, because a mailbox comes in two kinds. One that the server
     * renders carries its conversations in the page. One that the browser draws
     * carries nothing there, asks for them once it is open, and has them in the
     * answer. Which kind this site is was not known when this was written, and it
     * can change without notice, so both are read and the shape decides.
     *
     * <p>An answer the page received can make a reading better. It can only make
     * one emptier on two signals at once: an empty list of conversations in it, and
     * an address that names the same thing. A stray answer about something else,
     * with an empty list under a likely name, is not allowed to turn a page nobody
     * could read into an empty mailbox: that is the one confusion this whole feature
     * exists to prevent. The address never decides what a mailbox is. It is only
     * asked to agree, in the one case where the shape alone is too little to go on,
     * because the measured mailbox arrives as an answer and an empty one has to be
     * sayable.
     *
     * <p>Pure, so the choosing is pinned by frozen samples like the recognising.
     */
    public static Choice choose(Map<String, Object> props, List<Browser.Heard> heard,
                                boolean inbox, String wantedId) {
        Shapes.Reading own = inbox ? Shapes.inbox(props) : Shapes.thread(props, wantedId);
        Choice best = new Choice(own, "the page's own data");
        if (own.usable()) {
            return best;
        }
        for (Browser.Heard h : heard == null ? List.<Browser.Heard>of() : heard) {
            Map<String, Object> blob = new java.util.LinkedHashMap<>();
            blob.put("answer", h.json());
            Shapes.Reading r = inbox ? Shapes.inbox(blob) : Shapes.thread(blob, wantedId);
            boolean better = r.usable()
                    || ("partial_structure".equals(r.state())
                    && !"partial_structure".equals(best.reading().state()))
                    || ("inbox_empty".equals(r.state())
                    && "unknown_structure".equals(best.reading().state())
                    && namesAListing(h.url()));
            if (better) {
                // The keys reported stay the page's own: they describe the page, and
                // "answer" would describe nothing.
                best = new Choice(new Shapes.Reading(r.state(), r.convos(), own.keys(),
                        r.missing()), "an answer the page received from " + h.url());
            }
            if (r.usable()) {
                break;
            }
        }
        return best;
    }

    /** One look at the page, which is both what to type into and what it holds. */
    private Composer composer(Page page) {
        Map<String, Object> raw = Json.map(page.evaluate(Js.COMPOSER));
        List<String> boxes = new ArrayList<>();
        String chosen = null;
        String holds = "";
        for (Object o : Json.list(raw.get("boxes"))) {
            Map<String, Object> box = Json.map(o);
            String n = box.get("name") == null ? "" : String.valueOf(box.get("name"));
            boxes.add(n);
            // By its name, exactly as the button is. Measured on the first dry run
            // against the live site: the first box on a conversation page is the
            // site's own search bar, and "the first thing that can be typed into"
            // would have typed a message to a seller into a search for ads.
            if (chosen == null && named(List.of(n), props.talk().composerNames()) != null) {
                chosen = n;
                Object v = box.get("value");
                holds = v == null ? "" : String.valueOf(v);
            }
        }
        List<String> buttons = new ArrayList<>();
        for (Object o : Json.list(raw.get("buttons"))) {
            buttons.add(String.valueOf(o));
        }
        return new Composer(chosen != null, chosen, namedSendButton(buttons), holds, boxes,
                buttons);
    }

    /** Whether an address ends on a word for a list of conversations. */
    private static boolean namesAListing(String url) {
        if (url == null) {
            return false;
        }
        String path = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        String last = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        return List.of("conversations", "threads", "discussions", "inbox").contains(last);
    }

    /**
     * The send button, by name, in the order the names were measured.
     *
     * <p>By name and never by index. A positional click is what once landed beside
     * the button, and a test bans the verbs that would allow one back in.
     */
    private String namedSendButton(List<String> buttons) {
        return named(buttons, props.talk().sendButtonNames());
    }

    /** The first button whose name matches one we are looking for, in that order. */
    private static String named(List<String> buttons, List<String> wanted) {
        for (String want : wanted) {
            for (String seen : buttons) {
                if (seen.equalsIgnoreCase(want)) {
                    return seen;
                }
            }
        }
        return null;
    }

    /** Give the page a moment to put a form on screen, which is not a page load. */
    private static void settle() {
        sleep(2_000);
    }

    // ------------------------------------------------------------------ sending

    /**
     * Type one message, click once, then count.
     *
     * <p>All of it under one lock, in one pass, with no loop and no retry. The
     * checks that can refuse all run before anything is typed, so a refusal leaves
     * the conversation exactly as it was.
     *
     * @param permit proof that the autonomy level allows this. Unused as a value,
     *               and that is the point: it cannot be called without one.
     * @param seen   the message count the caller read a moment ago. If the thread
     *               has moved since, this refuses rather than writing into a
     *               conversation nobody has read.
     * @param dry    run every check, find the composer and the button, send nothing.
     */
    public Sent send(Permit permit, String url, String id, String text, int seen,
                     boolean dry) {
        return gesture(permit, url, id, text, seen, dry, null);
    }

    /**
     * Open a conversation about an ad, from the ad's own page.
     *
     * <p>One extra click than a reply, and that is the whole difference in the
     * machinery: the form has to be opened before there is anything to type into.
     * Everything after that is the same single path, so there is still exactly one
     * place in this file where text is typed.
     */
    public Sent contact(Permit permit, String adId, String text, boolean dry) {
        // No count to compare against: a conversation that does not exist yet has no
        // messages, so there is nothing for the token to protect and -1 says so.
        return gesture(permit, adUrl(adId), null, text, -1, dry, CONTACT_NAMES);
    }

    private Sent gesture(Permit permit, String url, String id, String text, int seen,
                         boolean dry, List<String> openWith) {
        if (permit == null) {
            throw new LbcException(LbcException.Kind.AUTONOMY, "no permission to send");
        }
        if (text == null || text.isBlank()) {
            throw new LbcException(LbcException.Kind.NOT_FOUND, "there is no message to send");
        }
        long started = System.currentTimeMillis();
        return listening(page -> {
            park(page, url);

            if (openWith != null) {
                Composer onThePage = composer(page);
                String opener = named(onThePage.buttons(), openWith);
                if (opener == null) {
                    return new Sent("contact_button_not_found", 0, 0, took(started),
                            "no button on this ad is named any of "
                            + String.join(", ", openWith) + ", so nothing was typed. Buttons"
                            + " the page does have: "
                            + String.join(" | ", onThePage.buttons()), onThePage.buttons());
                }
                if (dry) {
                    return new Sent("dry", 0, 0, took(started),
                            "the contact button is \"" + opener + "\" and it was not clicked."
                            + " Nothing was sent.", onThePage.buttons());
                }
                Walls.click(page.getByRole(AriaRole.BUTTON,
                        new Page.GetByRoleOptions().setName(opener)).first());
                settle();
            }

            Shapes.Reading before = recognise(read(page), false, id).reading();

            // A reading that cannot tell our messages from theirs cannot confirm a
            // send, and a send that cannot be confirmed is the one thing this refuses
            // to do. So it stops here, before anything is typed. A brand new
            // conversation is the one exception: it has no messages to count yet, and
            // that is not the same thing as a page nobody can read.
            if (!before.countable() && openWith == null) {
                return new Sent(before.state(), before.count(), before.count(),
                        took(started), "the conversation could not be read well enough to"
                        + " count our own messages, so nothing was typed. Missing: "
                        + String.join(", ", before.missing()) + ". Keys the page exposed: "
                        + String.join(", ", before.keys()), List.of());
            }
            int now = before.countable() ? before.count() : 0;

            // The token. This is what makes "never retry blind" arithmetic instead of
            // advice: if an earlier send actually landed, the count moved, and the
            // retry is refused by subtraction rather than by good intentions.
            if (seen >= 0 && seen != now) {
                return new Sent("thread_moved", now, now, took(started),
                        "the conversation had " + seen + " messages when you read it and has "
                        + now + " now, so nothing was typed. Read it again: something arrived.",
                        List.of());
            }

            Shapes.Msg last = before.countable() ? before.last() : null;
            if (last != null && last.mine()
                    && Text.squeeze(last.body()).equals(Text.squeeze(text))) {
                return new Sent("already_sent", now, now, took(started),
                        "this exact message is already the last one in the conversation, so"
                        + " nothing was typed. Sending twice is the failure a counterpart"
                        + " actually notices.", List.of());
            }

            // The page has to be on the conversation that was asked for, at the moment
            // of typing and not merely when it was opened. The address keeps the
            // conversation's id for as long as that conversation is the one shown,
            // which was measured, so an address without it means the composer on
            // screen belongs to somebody else.
            if (id != null && !String.valueOf(page.url()).contains(id)) {
                return new Sent("wrong_conversation", now, now, took(started),
                        "the page is no longer on the conversation that was asked for, so"
                        + " nothing was typed. Whatever is on screen now would have received"
                        + " the message.", List.of());
            }

            Composer found = composer(page);
            if (!found.found()) {
                return new Sent("composer_not_found", now, now, took(started),
                        "no box on this page is named any of "
                        + String.join(", ", props.talk().composerNames())
                        + ", and a box is never chosen by position here, so nothing was typed."
                        + " Boxes the page does have: " + String.join(" | ", found.boxes()),
                        found.boxes());
            }
            if (found.button() == null) {
                return new Sent("send_button_not_found", now, now, took(started),
                        "no button is named any of " + String.join(", ",
                        props.talk().sendButtonNames()) + ", and a button is never clicked"
                        + " by position here. Buttons the page does have: "
                        + String.join(" | ", found.buttons()), found.buttons());
            }
            if (dry) {
                return new Sent("dry", now, now, took(started),
                        "every check passed and nothing was sent. Composer: \""
                        + found.box() + "\". Send button: \"" + found.button() + "\".",
                        found.buttons());
            }

            Locator box = page.getByRole(AriaRole.TEXTBOX,
                    new Page.GetByRoleOptions().setName(found.box()).setExact(true));
            if (box.count() != 1) {
                return new Sent("composer_not_found", now, now, took(started),
                        box.count() + " boxes are named \"" + found.box() + "\" where exactly"
                        + " one was expected, so nothing was typed.", found.boxes());
            }
            box.fill(text);
            // Read it back before clicking anything. This is the cheap case of the
            // measured failure: if the text did not land, nothing has been sent and
            // nothing needs undoing.
            Composer after = composer(page);
            if (!Text.squeeze(after.holds()).equals(Text.squeeze(text))) {
                clear(box);
                return new Sent("typed_wrong", now, now, took(started),
                        "the composer does not hold what was meant to be sent, so nothing was"
                        + " clicked and it was cleared again.", after.buttons());
            }

            Locator button = page.getByRole(AriaRole.BUTTON,
                    new Page.GetByRoleOptions().setName(found.button())).first();
            if (button.count() == 0) {
                clear(box);
                return new Sent("send_button_not_found", now, now, took(started),
                        "the button named \"" + found.button() + "\" is no longer there, so"
                        + " the composer was cleared rather than leaving a half typed draft"
                        + " in a real conversation.", after.buttons());
            }
            Walls.click(button);

            Confirmed checked = confirm(page, now, text, id);
            Confirmation verdict = checked.verdict();
            List<Shapes.Msg> seenAfter = checked.reread() != null && checked.reread().countable()
                    && !checked.reread().convos().isEmpty()
                    ? checked.reread().convos().get(0).messages() : List.of();
            return new Sent(verdict.state(), verdict.before(), verdict.after(),
                    took(started), verdict.note(), List.of(), seenAfter);
        });
    }

    /** A verdict, and the reading it was reached on. */
    private record Confirmed(Confirmation verdict, Shapes.Reading reread) {
    }

    /**
     * Re-read until the count moves, or until the budget runs out.
     *
     * <p>Fifteen seconds by default, because every confirmed send in the journal
     * showed up inside the same minute. A wall while re-reading resolves to
     * unconfirmed and never to a retry: the message may well be sitting in that
     * conversation right now.
     */
    private Confirmed confirm(Page page, int before, String text, String id) {
        long deadline = System.currentTimeMillis() + props.talk().confirmWaitMs();
        Shapes.Reading last = null;
        while (System.currentTimeMillis() < deadline) {
            sleep(RECHECK_MS);
            try {
                // From nothing each time: an answer kept from before the click would
                // describe the conversation as it was, which is the one reading a
                // confirmation must not be made from.
                browser.listen();
                page.reload(new Page.ReloadOptions()
                        .setWaitUntil(WaitUntilState.DOMCONTENTLOADED).setTimeout(30_000));
                quiet(page);
                last = recognise(read(page), false, id).reading();
            } catch (RuntimeException e) {
                return new Confirmed(new Confirmation("unconfirmed", before, before,
                        "the conversation could not be read again after the click (" + e
                        + "). The message may well have been sent. Do not send it again: "
                        + Walls.where(props.viewer()) + " and look."), null);
            }
            if (last.countable() && last.count() != before) {
                break;
            }
        }
        return new Confirmed(verdict(before, text, last), last);
    }

    /**
     * What the counts say happened. Pure, which is why every outcome is tested.
     *
     * <p>The asymmetry is deliberate. Anything unclear resolves towards "it may
     * have been sent", never towards "try again", because one of those mistakes
     * costs a duplicate in front of a real person and the other costs a look.
     */
    public static Confirmation verdict(int before, String text, Shapes.Reading reread) {
        if (reread == null || !reread.countable()) {
            return new Confirmation("unconfirmed", before, before,
                    "the conversation could not be counted after the click, so whether the"
                    + " message went out is unknown. Assume it did and look, rather than"
                    + " sending it a second time.");
        }
        int after = reread.count();
        String wanted = Text.squeeze(text);
        long copies = reread.convos().isEmpty() ? 0 : reread.convos().get(0).messages().stream()
                .filter(m -> m.mine() && Text.squeeze(m.body()).equals(wanted)).count();

        if (copies > 1) {
            return new Confirmation("duplicate", before, after,
                    "this message is in the conversation " + copies + " times. That is the"
                    + " expensive failure here and it cannot be taken back. Stop, and look at"
                    + " the conversation before doing anything else.");
        }
        if (after >= before + 2) {
            return new Confirmation("duplicate", before, after,
                    "the conversation grew by " + (after - before) + " messages, not one."
                    + " Stop and look at it before doing anything else.");
        }
        if (after == before) {
            return new Confirmation("not_sent", before, after,
                    "nothing was sent: the conversation still has " + before + " messages."
                    + " Read it again before any other attempt, and do not simply repeat the"
                    + " call.");
        }
        Shapes.Msg last = reread.last();
        if (after == before + 1 && last != null && last.mine()
                && Text.squeeze(last.body()).equals(wanted)) {
            return new Confirmation("ok", before, after,
                    "sent, one copy only. The conversation now has " + after + " messages.");
        }
        return new Confirmation("unconfirmed", before, after,
                "the conversation grew by one, but the last message is not the one that was"
                + " typed. Something else arrived at the same moment. Look at it, and do not"
                + " send again.");
    }

    // ------------------------------------------------------------------ browsing

    /** The url of one conversation, from the site's own id. */
    public static String conversationUrl(String id) {
        return CONVERSATION_URL + id;
    }

    public static String adUrl(String id) {
        return AD_URL + id + ".htm";
    }

    /**
     * Bring the tab to a page and settle any check before reading anything.
     *
     * <p>Always navigates, unlike a search, which can read a page it is already
     * parked on. A conversation is the one thing here that changes while you are
     * looking at it.
     */
    private void park(Page page, String url) {
        sleep(props.pace().renderPause());
        // Before the page moves, so the answers it asks for while opening are kept.
        browser.listen();
        browser.moved();
        var response = page.navigate(url, new Page.NavigateOptions()
                .setWaitUntil(WaitUntilState.DOMCONTENTLOADED).setTimeout(45_000));
        Integer status = response == null ? null : response.status();
        if (status != null && (status == 404 || status == 410)) {
            // Said as what it is. The first live call landed on a 404 and reported a
            // page it could not recognise, which was true and useless: the page was
            // perfectly recognisable, as a page that does not exist.
            throw new LbcException(LbcException.Kind.UNKNOWN_STRUCTURE,
                    "the site answered " + status + " for " + url,
                    "that address does not exist any more, so the site has moved it. This"
                            + " is not an empty mailbox and not a wall. "
                            + capitalised(Walls.where(props.viewer())) + ", follow the"
                            + " site's own link to its messages, and report the address it"
                            + " lands on.");
        }
        quiet(page);
        Walls.acceptCookies(page);
        Walls.Outcome outcome = Walls.pass(page, browser::view, status);
        if (!outcome.ok()) {
            throw new LbcException(LbcException.Kind.WALL, outcome.reason(),
                    Walls.advice(props.viewer(), outcome.reason(), outcome.attempt()));
        }
    }

    /**
     * Wait for the page to stop asking for things.
     *
     * <p>A mailbox drawn in the browser has nothing to show when its document has
     * loaded: the conversations arrive afterwards. Reading before the page has gone
     * quiet would read an empty shell and report it faithfully.
     */
    private static void quiet(Page page) {
        try {
            page.waitForLoadState(LoadState.NETWORKIDLE,
                    new Page.WaitForLoadStateOptions().setTimeout(8_000));
        } catch (RuntimeException ignored) {
            // A page that keeps chattering is still a page.
        }
    }

    private static String capitalised(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Empty the composer, which is not the same verb as typing into it. */
    private static void clear(Locator box) {
        try {
            box.clear();
        } catch (RuntimeException ignored) {
            // A draft left behind is not a message sent, so this is worth trying and
            // not worth failing over.
        }
    }

    private static long took(long started) {
        return System.currentTimeMillis() - started;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(Math.max(0, ms));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
