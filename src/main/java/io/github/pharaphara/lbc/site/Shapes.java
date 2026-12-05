package io.github.pharaphara.lbc.site;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import io.github.pharaphara.lbc.Json;
import io.github.pharaphara.lbc.query.Query;

/**
 * Recognising a mailbox by its shape, with no browser anywhere in sight.
 *
 * <p>The Java twin of {@link Js#ADS_BY_SHAPE}, and deliberately on this side of
 * the process boundary rather than inside the page. A results blob runs close to
 * a megabyte, which is why ads are recognised in the page and only the handful of
 * counters crosses over. A mailbox is not that: tens of conversations, tens of
 * messages each. So the page hands back its own data and the recognising happens
 * here, where it can be pinned by frozen samples, including the sample where
 * nothing is recognisable at all.
 *
 * <p>Nothing here knows a path of keys. The site reorganises its structure
 * regularly, and a walk keyed on shape turns a redesign into a warning instead of
 * an empty mailbox. Which is the whole point of this class: an unreadable page and
 * an empty mailbox must never come back as the same answer. Confusing those two
 * would be the worst mistake this tool could make, because one of them is a
 * perfectly ordinary Sunday and the other means every number below is a lie.
 */
public final class Shapes {

    /** The same cap as the walk in the page, for the same reason: a blob can be
     * pathological, and a reader that never returns is worse than a short one. */
    private static final int CAP = 500;

    /** Below this, a body is too short to be a message anybody wrote. */
    private static final int SHORTEST_BODY = 1;

    private Shapes() {
    }

    // ------------------------------------------------------------------ what counts

    /** A field that could hold what somebody wrote. */
    private static final Set<String> BODY_KEYS = Set.of(
            "body", "text", "message", "content", "messagebody", "texte");

    /** A field that could hold when they wrote it. */
    private static final Set<String> TIME_KEYS = Set.of(
            "createdat", "created", "date", "timestamp", "sentat", "sendat",
            "senton", "at", "time", "updatedat");

    /** A field that could say who wrote it. */
    private static final Set<String> WHO_KEYS = Set.of(
            "author", "sender", "senderid", "from", "fromid", "userid", "user",
            "isme", "own", "mine", "direction", "side", "type", "emitter");

    /** Values of a who-field that mean the message is ours. */
    private static final Set<String> MINE_WORDS = Set.of(
            "me", "self", "mine", "own", "owner", "sent", "out", "outbound",
            "sender", "moi", "envoye", "true");

    /** Values of a who-field that mean the message is theirs. */
    private static final Set<String> THEIRS_WORDS = Set.of(
            "them", "their", "other", "partner", "received", "in", "inbound",
            "recipient", "counterpart", "false");

    /** A key whose name says it holds a list of conversations. */
    private static final Set<String> MAILBOX_WORDS = Set.of(
            "conversation", "conversations", "thread", "threads", "messages",
            "inbox", "mailbox", "discussion", "discussions", "messagerie");

    // ------------------------------------------------------------------ the answer

    /**
     * One message, as far as it could be recognised.
     *
     * @param key     a stable identity: the site's own id if it gave one, else a
     *                digest of what the message is
     * @param at      when, verbatim from the site, because reformatting a stamp we
     *                have not measured would be inventing a format
     * @param side    "you", "them", or "unknown" when the page does not say
     * @param body    what was written
     * @param signals how many of the three independent signals were found, which is
     *                what decides whether this reading can be trusted to count our
     *                own messages
     */
    public record Msg(String key, String at, String side, String body, int signals) {

        public boolean mine() {
            return "you".equals(side);
        }
    }

    /** One conversation. {@code messages} is empty in an inbox listing. */
    public record Convo(String id, String adId, String who, String url, String lastAt,
                        List<Msg> messages, int signals) {
    }

    /**
     * What a page turned out to be.
     *
     * @param state   one of ok, partial_structure, inbox_empty, unknown_structure
     * @param convos  what was recognised
     * @param keys    the top level keys the page exposed, which is the one thing
     *                worth having when nothing was recognised: it turns a dead end
     *                into a measurement somebody can act on in a single pass
     * @param missing the signals that were looked for and not found, in words
     */
    public record Reading(String state, List<Convo> convos, List<String> keys,
                          List<String> missing) {

        public boolean usable() {
            return "ok".equals(state);
        }

        /**
         * Whether a message may be sent into this.
         *
         * <p>No, unless every message says who wrote it. Confirming a send means
         * counting our own messages before and after, so a reading that cannot tell
         * our messages from theirs cannot confirm anything, and a send that cannot
         * be confirmed is exactly what this whole feature refuses to do.
         */
        public boolean countable() {
            return "ok".equals(state);
        }

        public int count() {
            return convos.isEmpty() ? 0 : convos.get(0).messages().size();
        }

        public Msg last() {
            List<Msg> all = convos.isEmpty() ? List.of() : convos.get(0).messages();
            return all.isEmpty() ? null : all.get(all.size() - 1);
        }
    }

    // ------------------------------------------------------------------ reading

    /** The conversations of a mailbox page. */
    public static Reading inbox(Map<String, Object> pageProps) {
        List<String> keys = new ArrayList<>(pageProps == null ? Set.of() : pageProps.keySet());
        if (pageProps == null || pageProps.isEmpty()) {
            return new Reading("unknown_structure", List.of(), keys,
                    List.of("anything at all: the page exposed no data"));
        }
        List<Map<String, Object>> rows = walk(pageProps, Shapes::looksLikeConvo, CAP);
        if (rows.isEmpty()) {
            // Told apart on purpose. A mailbox container that exists and holds
            // nothing is an ordinary empty mailbox, measured on a real account. No
            // container at all means the page is not what we think it is, and
            // rendering that as "no conversations" would be a lie with a number on
            // it.
            if (emptyMailbox(pageProps)) {
                return new Reading("inbox_empty", List.of(), keys, List.of());
            }
            return new Reading("unknown_structure", List.of(), keys,
                    List.of("a list of conversations"));
        }
        List<Convo> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            out.add(convo(row));
        }
        return new Reading("ok", out, keys, List.of());
    }

    /** The messages of one conversation page, when the page holds only that one. */
    public static Reading thread(Map<String, Object> pageProps) {
        return thread(pageProps, null);
    }

    /**
     * The messages of one conversation, out of a blob that may hold several.
     *
     * <p>A conversation page tends to carry more than the conversation: the list
     * down the side comes along, each entry with its own last message. Reading every
     * message in the blob would then count those as part of the open conversation,
     * and a count that is wrong by the number of other conversations is exactly what
     * a send must never be confirmed against.
     *
     * <p>So the conversation asked for is picked by its id when the blob holds
     * several. When it cannot be picked, the answer is that it cannot, with how many
     * there were. Guessing which one is open would be guessing the one number
     * everything downstream depends on.
     */
    public static Reading thread(Map<String, Object> pageProps, String wantedId) {
        List<String> keys = new ArrayList<>(pageProps == null ? Set.of() : pageProps.keySet());
        if (pageProps == null || pageProps.isEmpty()) {
            return new Reading("unknown_structure", List.of(), keys,
                    List.of("anything at all: the page exposed no data"));
        }
        Map<String, Object> scope = pageProps;
        List<Map<String, Object>> held = walk(pageProps, Shapes::looksLikeConvo, CAP);
        if (held.size() == 1) {
            scope = held.get(0);
        } else if (held.size() > 1) {
            Map<String, Object> wanted = null;
            for (Map<String, Object> c : held) {
                String id = str(c, "id", "conversation_id", "conversationId", "thread_id");
                if (wantedId != null && wantedId.equals(id)) {
                    wanted = c;
                    break;
                }
            }
            if (wanted == null) {
                return new Reading("unknown_structure", List.of(), keys,
                        List.of("which of the " + held.size()
                                + " conversations in this data is the one that was asked for"));
            }
            scope = wanted;
        }
        List<Map<String, Object>> found = walk(scope, Shapes::looksLikeMessage, CAP);
        if (found.isEmpty()) {
            if (emptyMailbox(pageProps)) {
                return new Reading("inbox_empty", List.of(), keys, List.of());
            }
            return new Reading("unknown_structure", List.of(), keys, List.of("any message"));
        }
        List<Msg> msgs = new ArrayList<>();
        for (Map<String, Object> m : found) {
            msgs.add(message(m));
        }
        // The conversation these messages were read out of, and not merely the first
        // one in the data: its name and its ad are what the answer is labelled with.
        Map<String, Object> about = scope == pageProps
                ? first(walk(pageProps, Shapes::looksLikeConvo, 1)) : scope;
        Convo one = new Convo(str(about, "id", "conversation_id", "conversationId"),
                adId(about), who(about), str(about, "url", "link"),
                msgs.isEmpty() ? null : msgs.get(msgs.size() - 1).at(), msgs, 0);

        List<String> missing = new ArrayList<>();
        boolean everybodyNamed = msgs.stream().noneMatch(m -> "unknown".equals(m.side()));
        if (!everybodyNamed) {
            missing.add("who wrote each message");
        }
        // Not a detail. Without it, before and after cannot be compared, so no send
        // can be confirmed, so no send happens. Degrading here is the right failure.
        String state = everybodyNamed ? "ok" : "partial_structure";
        return new Reading(state, List.of(one), keys, missing);
    }

    // ------------------------------------------------------------------ the walk

    /**
     * Every object in a blob that passes a test, by shape and never by path.
     *
     * <p>Lifted from the walk that already reads ads out of a page, down to the
     * cap: the site reorganises its structure regularly, and a reader that follows
     * a fixed path of keys stops finding anything the day one of them is renamed,
     * silently and with a perfectly plausible empty result to show for it.
     */
    static List<Map<String, Object>> walk(Object root, Predicate<Map<String, Object>> looksRight,
                                          int cap) {
        List<Map<String, Object>> found = new ArrayList<>();
        walk(root, looksRight, cap, found, 0);
        return found;
    }

    @SuppressWarnings("unchecked")
    private static void walk(Object x, Predicate<Map<String, Object>> looksRight, int cap,
                             List<Map<String, Object>> found, int depth) {
        if (x == null || found.size() >= cap || depth > 24) {
            return;
        }
        if (x instanceof List<?> list) {
            for (Object o : list) {
                walk(o, looksRight, cap, found, depth + 1);
            }
            return;
        }
        if (!(x instanceof Map<?, ?> raw)) {
            return;
        }
        Map<String, Object> map = (Map<String, Object>) raw;
        if (looksRight.test(map)) {
            found.add(map);
            return;
        }
        for (Object v : map.values()) {
            walk(v, looksRight, cap, found, depth + 1);
        }
    }

    /**
     * Three independent signals make a message.
     *
     * <p>Something written, when it was written, and who wrote it. Any two of them
     * is enough to call an object a message, because the third is exactly what we
     * expect to be missing when the site renames a field. The count is kept so the
     * caller can refuse to send into a reading it cannot count.
     */
    static boolean looksLikeMessage(Map<String, Object> o) {
        return signals(o) >= 2 && bodyOf(o) != null;
    }

    private static int signals(Map<String, Object> o) {
        int n = 0;
        if (bodyOf(o) != null) {
            n++;
        }
        if (pick(o, TIME_KEYS) != null) {
            n++;
        }
        if (pick(o, WHO_KEYS) != null) {
            n++;
        }
        return n;
    }

    /** A conversation is something that carries messages, or at least one. */
    static boolean looksLikeConvo(Map<String, Object> o) {
        for (Map.Entry<String, Object> e : o.entrySet()) {
            if (!MAILBOX_WORDS.contains(fold(e.getKey()))) {
                continue;
            }
            for (Object item : Json.list(e.getValue())) {
                if (item instanceof Map<?, ?> m && looksLikeMessage(cast(m))) {
                    return true;
                }
            }
        }
        boolean hasLast = o.keySet().stream().anyMatch(k -> fold(k).contains("lastmessage"));
        return hasLast && (pick(o, Set.of("id", "conversationid", "threadid")) != null);
    }

    /**
     * A mailbox container that exists and holds nothing.
     *
     * <p>Measured rather than imagined: on 14 September 2026 the account this was
     * built against had an empty mailbox and no conversation at all. That is a
     * state worth having a name for.
     */
    static boolean emptyMailbox(Object root) {
        return emptyMailbox(root, 0);
    }

    @SuppressWarnings("unchecked")
    private static boolean emptyMailbox(Object x, int depth) {
        if (x == null || depth > 24) {
            return false;
        }
        if (x instanceof List<?> list) {
            for (Object o : list) {
                if (emptyMailbox(o, depth + 1)) {
                    return true;
                }
            }
            return false;
        }
        if (!(x instanceof Map<?, ?> raw)) {
            return false;
        }
        Map<String, Object> map = (Map<String, Object>) raw;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (MAILBOX_WORDS.contains(fold(e.getKey())) && e.getValue() instanceof List<?> l
                    && l.isEmpty()) {
                return true;
            }
        }
        for (Object v : map.values()) {
            if (emptyMailbox(v, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ one of each

    private static Convo convo(Map<String, Object> row) {
        List<Msg> msgs = new ArrayList<>();
        for (Map<String, Object> m : walk(row, Shapes::looksLikeMessage, CAP)) {
            msgs.add(message(m));
        }
        String lastAt = msgs.isEmpty() ? str(row, "lastmessageat", "updated_at", "date")
                : msgs.get(msgs.size() - 1).at();
        return new Convo(str(row, "id", "conversation_id", "conversationId", "thread_id"),
                adId(row), who(row), str(row, "url", "link", "path"), lastAt, msgs,
                msgs.isEmpty() ? 0 : msgs.get(0).signals());
    }

    private static Msg message(Map<String, Object> o) {
        String body = bodyOf(o);
        String at = asText(pick(o, TIME_KEYS));
        String side = side(o);
        String id = str(o, "id", "message_id", "messageId", "uuid");
        String key = id != null && !id.isBlank() ? id : null;
        return new Msg(key, at, side, body == null ? "" : body, signals(o));
    }

    /**
     * Which side wrote it, or that the page does not say.
     *
     * <p>"Does not say" is a real answer and gets returned as one. Guessing it
     * would guess wrong about the only thing a confirmation depends on.
     */
    private static String side(Map<String, Object> o) {
        for (String k : o.keySet()) {
            String f = fold(k);
            if (!WHO_KEYS.contains(f)) {
                continue;
            }
            Object v = o.get(k);
            if (v == null) {
                continue;
            }
            if (v instanceof Boolean b) {
                // A boolean whose name is about me reads straight. One whose name is
                // about them reads the other way round, and reading it straight would
                // label every message backwards.
                boolean aboutMe = f.equals("isme") || f.equals("own") || f.equals("mine");
                return b == aboutMe ? "you" : "them";
            }
            String word = fold(asText(v));
            if (MINE_WORDS.contains(word)) {
                return "you";
            }
            if (THEIRS_WORDS.contains(word)) {
                return "them";
            }
        }
        return "unknown";
    }

    private static String bodyOf(Map<String, Object> o) {
        for (String k : o.keySet()) {
            if (!BODY_KEYS.contains(fold(k))) {
                continue;
            }
            Object v = o.get(k);
            if (v instanceof String s && s.strip().length() >= SHORTEST_BODY) {
                return s;
            }
        }
        return null;
    }

    private static String adId(Map<String, Object> o) {
        if (o == null) {
            return null;
        }
        for (String k : o.keySet()) {
            String f = fold(k);
            if (f.equals("adid") || f.equals("listid") || f.equals("itemid")
                    || f.equals("adlistid")) {
                return asText(o.get(k));
            }
        }
        return null;
    }

    private static String who(Map<String, Object> o) {
        if (o == null) {
            return null;
        }
        for (String k : o.keySet()) {
            String f = fold(k);
            if (f.equals("name") || f.equals("pseudo") || f.equals("partner")
                    || f.equals("counterpart") || f.equals("interlocutor")) {
                Object v = o.get(k);
                if (v instanceof String s && !s.isBlank()) {
                    return s;
                }
                if (v instanceof Map<?, ?> m) {
                    String nested = who(cast(m));
                    if (nested != null) {
                        return nested;
                    }
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ plumbing

    private static Object pick(Map<String, Object> o, Set<String> names) {
        for (String k : o.keySet()) {
            if (names.contains(fold(k)) && o.get(k) != null) {
                return o.get(k);
            }
        }
        return null;
    }

    private static String str(Map<String, Object> o, String... names) {
        if (o == null) {
            return null;
        }
        Set<String> wanted = new LinkedHashSet<>();
        for (String n : names) {
            wanted.add(fold(n));
        }
        Object v = pick(o, wanted);
        return v == null ? null : asText(v);
    }

    private static String asText(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Double d && d == Math.floor(d) && !d.isInfinite()) {
            return String.valueOf(d.longValue());
        }
        return String.valueOf(v);
    }

    private static Map<String, Object> first(List<Map<String, Object>> rows) {
        return rows.isEmpty() ? new LinkedHashMap<>() : rows.get(0);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    /**
     * One folding rule for the whole tool, in Query, with the gaps closed up.
     *
     * <p>Query folds a separator into a space, which is right for a category name
     * a person types. A key name is not typed by anyone, and the site writes the
     * same field as {@code created_at}, {@code createdAt} and {@code created-at}
     * depending on where it appears, so here the space goes too and all three fold
     * to one word.
     */
    private static String fold(String s) {
        return Query.fold(s).replace(" ", "");
    }
}
