package io.github.pharaphara.lbc.site;

import java.util.ArrayList;
import java.util.Comparator;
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
 * messages each. So the data comes across and the recognising happens here, where
 * it can be pinned by frozen samples, including the sample where nothing is
 * recognisable at all.
 *
 * <p>Nothing here knows a path of keys. The site reorganises its structure
 * regularly, and a reader keyed on shape turns a redesign into a warning instead
 * of an empty mailbox. Which is the whole point of this class: an unreadable page
 * and an empty mailbox must never come back as the same answer. Confusing those
 * two would be the worst mistake this tool could make, because one of them is a
 * perfectly ordinary Sunday and the other means every number below is a lie.
 *
 * <p>What the shapes are was measured on 5 December 2026, on a signed-in session,
 * and three things in here exist because of what that showed. A mailbox is a list
 * of conversations that carry no messages at all: the messages are somewhere else.
 * Who wrote a message is a flag, not a name. And the answer that holds a
 * conversation's messages also describes the conversation, in a block beside them
 * rather than around them. The first version of this class assumed the opposite on
 * all three counts, read the wrong answer as the mailbox, and named nobody.
 */
public final class Shapes {

    /** The same cap as the walk in the page, for the same reason: a blob can be
     * pathological, and a reader that never returns is worse than a short one. */
    private static final int CAP = 500;

    /** How deep a blob is followed. Past this it is not data, it is a trap. */
    private static final int DEPTH = 24;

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

    /** A field that says who wrote it, in a word. */
    private static final Set<String> WHO_KEYS = Set.of(
            "author", "sender", "senderid", "from", "fromid", "userid", "user",
            "direction", "side", "emitter");

    /** A flag that is true when the message is ours. Measured: {@code outgoing}. */
    private static final Set<String> MINE_FLAGS = Set.of(
            "outgoing", "isoutgoing", "isme", "own", "mine", "ismine", "sentbyme", "fromme");

    /** A flag that is true when the message is theirs, so it reads the other way. */
    private static final Set<String> THEIRS_FLAGS = Set.of(
            "incoming", "isincoming", "received", "frompartner", "isfrompartner");

    /** Values of a who-field that mean the message is ours. */
    private static final Set<String> MINE_WORDS = Set.of(
            "me", "self", "mine", "own", "owner", "sent", "out", "outbound", "outgoing",
            "sender", "moi", "envoye");

    /** Values of a who-field that mean the message is theirs. */
    private static final Set<String> THEIRS_WORDS = Set.of(
            "them", "their", "other", "partner", "received", "in", "inbound", "incoming",
            "recipient", "counterpart");

    /** A field that says what kind of message it is. */
    private static final Set<String> KIND_KEYS = Set.of("type", "kind", "messagetype");

    /**
     * What a kind says when nobody wrote the message. Measured as
     * {@code ApiIntegrationMessage}, where a person's is {@code ApiTextMessage}.
     */
    private static final Set<String> SITE_WORDS = Set.of(
            "integration", "system", "automatic", "notification", "service");

    /** A key whose name says its list is a list of conversations. */
    private static final Set<String> LISTING_WORDS = Set.of(
            "conversations", "threads", "discussions", "inbox", "mailbox");

    /** What identifies a conversation. */
    private static final Set<String> ID_KEYS = Set.of("id", "conversationid", "threadid");

    /** What says who the conversation is with. */
    private static final Set<String> PARTNER_KEYS = Set.of(
            "partner", "partners", "partnername", "counterpart", "interlocutor", "pseudo",
            "recipient");

    /** What says which ad it is about. */
    private static final Set<String> ITEM_KEYS = Set.of(
            "item", "ad", "itemid", "adid", "listid", "adlistid");

    /** A count of everything there is, as opposed to everything that was sent. */
    private static final Set<String> TOTAL_KEYS = Set.of(
            "items", "total", "totalcount", "totalitems");

    // ------------------------------------------------------------------ the answer

    /**
     * One message, as far as it could be recognised.
     *
     * @param key     a stable identity: the site's own id if it gave one, else a
     *                digest of what the message is
     * @param at      when, verbatim from the site, because reformatting a stamp
     *                would be inventing a format
     * @param side    "you", "them", "site" for a message nobody wrote, or "unknown"
     *                when the data does not say
     * @param body    what was written
     * @param signals how many of the three independent signals were found
     */
    public record Msg(String key, String at, String side, String body, int signals) {

        public boolean mine() {
            return "you".equals(side);
        }
    }

    /**
     * One conversation.
     *
     * @param messages empty in a mailbox listing, which is what was measured: the
     *                 list says who and about what, never what was said
     * @param about    the title of the ad, which is how a person knows which
     *                 conversation this is
     * @param preview  the start of the last message, when the listing gives one
     */
    public record Convo(String id, String adId, String who, String url, String lastAt,
                        List<Msg> messages, int signals, String about, String preview) {

        public Convo(String id, String adId, String who, String url, String lastAt,
                     List<Msg> messages, int signals) {
            this(id, adId, who, url, lastAt, messages, signals, null, null);
        }
    }

    /**
     * What a blob turned out to be.
     *
     * @param state   one of ok, partial_structure, inbox_empty, unknown_structure
     * @param convos  what was recognised
     * @param keys    the top level keys of the blob, which is the one thing worth
     *                having when nothing was recognised: it turns a dead end into a
     *                measurement somebody can act on in a single pass
     * @param missing what was looked for and not found, in words. With a state of
     *                ok it is a caveat rather than a failure, such as a mailbox
     *                that has another page
     */
    public record Reading(String state, List<Convo> convos, List<String> keys,
                          List<String> missing) {

        public boolean usable() {
            return "ok".equals(state);
        }

        /**
         * Whether a message may be sent into this.
         *
         * <p>No, unless every message says who wrote it and all of them are here.
         * Confirming a send means counting our own messages before and after, so a
         * reading that cannot tell our messages from theirs, or that only holds a
         * page of them, cannot confirm anything. And a send that cannot be confirmed
         * is exactly what this whole feature refuses to do.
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

    // ------------------------------------------------------------------ a mailbox

    /**
     * The conversations of a mailbox.
     *
     * <p>A mailbox is a list, under a name that says so, whose entries each have an
     * id and say who or what they are about. The largest such list in the blob is
     * the mailbox. Nothing else is: in particular not an answer that merely contains
     * messages, which is what the first version took for one.
     */
    public static Reading inbox(Map<String, Object> blob) {
        List<String> keys = new ArrayList<>(blob == null ? Set.of() : blob.keySet());
        if (blob == null || blob.isEmpty()) {
            return new Reading("unknown_structure", List.of(), keys,
                    List.of("anything at all: the page exposed no data"));
        }
        Listing listing = new Listing();
        findListing(blob, listing, 0);
        if (listing.entries.isEmpty()) {
            // Told apart on purpose. A list of conversations that exists and holds
            // nothing is an ordinary empty mailbox, measured on a real account. No
            // such list at all means the blob is not a mailbox, and rendering that
            // as "no conversations" would be a lie with a number on it.
            if (listing.sawAnEmptyOne) {
                return new Reading("inbox_empty", List.of(), keys, List.of());
            }
            return new Reading("unknown_structure", List.of(), keys,
                    List.of("a list of conversations"));
        }
        List<Convo> out = new ArrayList<>();
        for (Map<String, Object> entry : listing.entries) {
            out.add(convo(entry));
        }
        List<String> caveats = new ArrayList<>();
        if (hasAnotherPage(blob, 0)) {
            caveats.add("the rest of the mailbox: the site says there is another page, and"
                    + " only this one was read");
        }
        return new Reading("ok", out, keys, caveats);
    }

    private static final class Listing {
        private List<Map<String, Object>> entries = List.of();
        private boolean sawAnEmptyOne;
    }

    @SuppressWarnings("unchecked")
    private static void findListing(Object x, Listing into, int depth) {
        if (x == null || depth > DEPTH) {
            return;
        }
        if (x instanceof List<?> list) {
            for (Object o : list) {
                findListing(o, into, depth + 1);
            }
            return;
        }
        if (!(x instanceof Map<?, ?> raw)) {
            return;
        }
        Map<String, Object> map = (Map<String, Object>) raw;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (LISTING_WORDS.contains(fold(e.getKey())) && e.getValue() instanceof List<?> l) {
                if (l.isEmpty()) {
                    into.sawAnEmptyOne = true;
                    continue;
                }
                List<Map<String, Object>> entries = new ArrayList<>();
                for (Object o : l) {
                    if (o instanceof Map<?, ?> m && looksLikeEntry(cast(m))) {
                        entries.add(cast(m));
                    }
                }
                if (entries.size() > into.entries.size()) {
                    into.entries = entries;
                }
            }
        }
        for (Object v : map.values()) {
            findListing(v, into, depth + 1);
        }
    }

    /**
     * Something that describes one conversation: an id, and who or what about.
     *
     * <p>Also true of the block that sits beside a conversation's messages and
     * describes it, which is how the conversation behind a list of messages gets
     * its name.
     */
    static boolean looksLikeEntry(Map<String, Object> o) {
        if (pick(o, ID_KEYS) == null) {
            return false;
        }
        for (String k : o.keySet()) {
            String f = fold(k);
            if (PARTNER_KEYS.contains(f) || ITEM_KEYS.contains(f) || f.contains("lastmessage")) {
                return true;
            }
        }
        return messageList(o) != null;
    }

    /** Whether the site says the listing goes on: a hash or a link to a next page. */
    @SuppressWarnings("unchecked")
    private static boolean hasAnotherPage(Object x, int depth) {
        if (x == null || depth > 4 || !(x instanceof Map<?, ?> raw)) {
            return false;
        }
        Map<String, Object> map = (Map<String, Object>) raw;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            String f = fold(e.getKey());
            if (f.contains("nextpage") && e.getValue() instanceof String s && !s.isBlank()) {
                return true;
            }
            if (hasAnotherPage(e.getValue(), depth + 1)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ a conversation

    /** The messages of one conversation, when the blob holds only that one. */
    public static Reading thread(Map<String, Object> blob) {
        return thread(blob, null);
    }

    /**
     * The messages of one conversation, out of a blob that may hold several.
     *
     * <p>A conversation's messages are a list of things that look like messages,
     * and whatever holds that list is where the conversation is. When the blob holds
     * several such lists, as a page carrying a sidebar does, the conversation asked
     * for is picked by its id. When it cannot be picked, the answer is that it
     * cannot, with how many there were: guessing which one is open would be guessing
     * the one number everything downstream depends on.
     *
     * <p>Two refusals are the point of this method, and both protect a send. If the
     * data says which conversation it is and it is not the one asked for, the
     * reading is refused, because a count from somebody else's conversation would
     * confirm a message that went elsewhere. And if the data says there are more
     * messages than it holds, the reading is only partial, because a page of a
     * conversation cannot be counted against the whole of it.
     */
    public static Reading thread(Map<String, Object> blob, String wantedId) {
        List<String> keys = new ArrayList<>(blob == null ? Set.of() : blob.keySet());
        if (blob == null || blob.isEmpty()) {
            return new Reading("unknown_structure", List.of(), keys,
                    List.of("anything at all: the page exposed no data"));
        }
        List<Map<String, Object>> holders = walk(blob, o -> messageList(o) != null, CAP);
        if (holders.isEmpty()) {
            return new Reading("unknown_structure", List.of(), keys, List.of("any message"));
        }
        Map<String, Object> holder = null;
        if (holders.size() == 1) {
            holder = holders.get(0);
        } else {
            for (Map<String, Object> h : holders) {
                if (wantedId != null && wantedId.equals(idOf(h))) {
                    holder = h;
                    break;
                }
            }
            if (holder == null) {
                return new Reading("unknown_structure", List.of(), keys,
                        List.of("which of the " + holders.size()
                                + " conversations in this data is the one that was asked for"));
            }
        }

        // The conversation these messages belong to: whatever holds them when that
        // describes a conversation, else the one block in the data that does.
        Map<String, Object> about = looksLikeEntry(holder) ? holder : null;
        if (about == null) {
            List<Map<String, Object>> described = walk(blob, Shapes::looksLikeEntry, CAP);
            if (described.size() == 1) {
                about = described.get(0);
            } else {
                for (Map<String, Object> d : described) {
                    if (wantedId != null && wantedId.equals(idOf(d))) {
                        about = d;
                        break;
                    }
                }
            }
        }
        String id = about == null ? null : idOf(about);
        if (wantedId != null && id != null && !wantedId.equals(id)) {
            return new Reading("unknown_structure", List.of(), keys,
                    List.of("the conversation that was asked for: this data is about"
                            + " another one"));
        }

        List<Msg> msgs = new ArrayList<>();
        for (Object o : messageList(holder)) {
            if (o instanceof Map<?, ?> m && looksLikeMessage(cast(m))) {
                msgs.add(message(cast(m)));
            }
        }
        inOrder(msgs);
        Convo one = new Convo(id, adId(about), who(about),
                about == null ? null : str(about, "url", "link"),
                msgs.get(msgs.size() - 1).at(), msgs, 0, title(about), null);

        List<String> missing = new ArrayList<>();
        if (msgs.stream().anyMatch(m -> "unknown".equals(m.side()))) {
            missing.add("who wrote each message");
        }
        Integer total = totalNear(blob, holder);
        if (total != null && total > msgs.size()) {
            missing.add("all the messages: " + msgs.size() + " of " + total
                    + " are in this data");
        }
        // Not a detail. Without both, before and after cannot be compared, so no
        // send can be confirmed, so no send happens. Degrading here is the right
        // failure.
        return new Reading(missing.isEmpty() ? "ok" : "partial_structure", List.of(one),
                keys, missing);
    }

    /**
     * Oldest first, when the stamps allow it.
     *
     * <p>Measured oldest first on the day, and not trusted to stay that way: the
     * last message is what a reply is checked against, so "last" has to mean latest
     * and not merely "at the end of whatever the site sent". Stamps in one format
     * sort as text, so they are only sorted when every message has one of the same
     * length.
     */
    private static void inOrder(List<Msg> msgs) {
        if (msgs.size() < 2) {
            return;
        }
        int length = msgs.get(0).at() == null ? -1 : msgs.get(0).at().length();
        for (Msg m : msgs) {
            if (m.at() == null || m.at().length() != length || length < 10
                    || !Character.isDigit(m.at().charAt(0))) {
                return;
            }
        }
        msgs.sort(Comparator.comparing(Msg::at));
    }

    /** The list of messages a map holds directly, or null when it holds none. */
    static List<Object> messageList(Map<String, Object> o) {
        for (Object v : o.values()) {
            if (!(v instanceof List<?> list) || list.isEmpty()) {
                continue;
            }
            for (Object item : list) {
                if (item instanceof Map<?, ?> m && looksLikeMessage(cast(m))) {
                    return Json.list(v);
                }
            }
        }
        return null;
    }

    /**
     * How many messages the site says there are, when it says so near them.
     *
     * <p>Looked for on the way down to the list and nowhere else, so that a count
     * of something unrelated elsewhere in the blob is not taken for it.
     */
    private static Integer totalNear(Map<String, Object> blob, Map<String, Object> holder) {
        List<Map<String, Object>> path = new ArrayList<>();
        if (!pathTo(blob, holder, path, 0)) {
            return null;
        }
        for (int i = path.size() - 1; i >= 0; i--) {
            Object v = pick(path.get(i), TOTAL_KEYS);
            if (v instanceof Number n) {
                return n.intValue();
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static boolean pathTo(Object x, Map<String, Object> target,
                                  List<Map<String, Object>> path, int depth) {
        if (x == null || depth > DEPTH) {
            return false;
        }
        if (x instanceof List<?> list) {
            for (Object o : list) {
                if (pathTo(o, target, path, depth + 1)) {
                    return true;
                }
            }
            return false;
        }
        if (!(x instanceof Map<?, ?> raw)) {
            return false;
        }
        Map<String, Object> map = (Map<String, Object>) raw;
        path.add(map);
        if (map == target) {
            return true;
        }
        for (Object v : map.values()) {
            if (pathTo(v, target, path, depth + 1)) {
                return true;
            }
        }
        path.remove(path.size() - 1);
        return false;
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
        if (x == null || found.size() >= cap || depth > DEPTH) {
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
        if (!"unknown".equals(side(o))) {
            n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ one of each

    private static Convo convo(Map<String, Object> entry) {
        List<Msg> msgs = new ArrayList<>();
        List<Object> held = messageList(entry);
        if (held != null) {
            for (Object o : held) {
                if (o instanceof Map<?, ?> m && looksLikeMessage(cast(m))) {
                    msgs.add(message(cast(m)));
                }
            }
            inOrder(msgs);
        }
        String lastAt = null;
        String preview = null;
        for (String k : entry.keySet()) {
            String f = fold(k);
            if (!f.contains("lastmessage") || !(entry.get(k) instanceof String s)) {
                continue;
            }
            if (f.endsWith("at") || f.endsWith("date")) {
                lastAt = s;
            } else if (f.endsWith("preview") || f.endsWith("text") || f.endsWith("body")) {
                preview = s;
            }
        }
        if (!msgs.isEmpty()) {
            Msg last = msgs.get(msgs.size() - 1);
            lastAt = last.at();
            preview = last.body();
        }
        return new Convo(idOf(entry), adId(entry), who(entry), str(entry, "url", "link", "path"),
                lastAt, msgs, msgs.isEmpty() ? 0 : msgs.get(0).signals(), title(entry), preview);
    }

    private static Msg message(Map<String, Object> o) {
        String body = bodyOf(o);
        String at = asText(pick(o, TIME_KEYS));
        String id = str(o, "id", "message_id", "messageId", "uuid");
        String key = id != null && !id.isBlank() ? id : null;
        return new Msg(key, at, side(o), body == null ? "" : body, signals(o));
    }

    /**
     * Which side wrote it, or that the data does not say.
     *
     * <p>"Does not say" is a real answer and gets returned as one. Guessing it
     * would guess wrong about the only thing a confirmation depends on.
     *
     * <p>Measured as a flag: true when the message is ours. A flag about them reads
     * the other way round, and reading it straight would label every message in a
     * conversation backwards, which is the kind of bug that quotes a seller their
     * own words back as though they were ours.
     */
    private static String side(Map<String, Object> o) {
        // The site itself, before anything else. Measured: a conversation carries
        // messages nobody wrote, "your offer was sent", "your payment is confirmed",
        // and they are flagged as incoming like anything the other person says. Read
        // as theirs, they would be quoted back to a seller as the seller's own words,
        // which is precisely the false statement this tool is told never to make.
        for (String k : o.keySet()) {
            if (KIND_KEYS.contains(fold(k)) && o.get(k) instanceof String s) {
                String kind = fold(s);
                for (String word : SITE_WORDS) {
                    if (kind.contains(word)) {
                        return "site";
                    }
                }
            }
        }
        for (String k : o.keySet()) {
            String f = fold(k);
            Object v = o.get(k);
            if (v instanceof Boolean b) {
                if (MINE_FLAGS.contains(f)) {
                    return b ? "you" : "them";
                }
                if (THEIRS_FLAGS.contains(f)) {
                    return b ? "them" : "you";
                }
                continue;
            }
            if (v == null || !WHO_KEYS.contains(f)) {
                continue;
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
            if (o.get(k) instanceof String s && !s.isBlank()) {
                return s;
            }
        }
        return null;
    }

    private static String idOf(Map<String, Object> o) {
        // The longer names first: a conversation's own id wins over a bare "id",
        // which in a block describing a conversation may be anybody's.
        String id = str(o, "conversation_id", "conversationId", "thread_id", "threadId");
        return id != null ? id : str(o, "id");
    }

    /** Which ad, whether it is given flat or as a block of its own. */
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
        for (String k : o.keySet()) {
            String f = fold(k);
            if ((f.equals("item") || f.equals("ad")) && o.get(k) instanceof Map<?, ?> m) {
                return str(cast(m), "id", "list_id", "ad_id");
            }
        }
        return null;
    }

    /** What the ad is called, which is how a person tells conversations apart. */
    private static String title(Map<String, Object> o) {
        if (o == null) {
            return null;
        }
        for (String k : o.keySet()) {
            String f = fold(k);
            if ((f.equals("item") || f.equals("ad")) && o.get(k) instanceof Map<?, ?> m) {
                String inside = str(cast(m), "subject", "title", "name");
                if (inside != null && !inside.isBlank()) {
                    return inside;
                }
            }
        }
        return str(o, "subject", "title", "item_subject", "itemSubject");
    }

    /** Who it is with, whether that is a word, a block, or a list of blocks. */
    private static String who(Map<String, Object> o) {
        if (o == null) {
            return null;
        }
        for (String k : o.keySet()) {
            String f = fold(k);
            if (!PARTNER_KEYS.contains(f) && !f.equals("name")) {
                continue;
            }
            Object v = o.get(k);
            if (v instanceof String s && !s.isBlank()) {
                return s;
            }
            if (v instanceof Map<?, ?> m) {
                String nested = str(cast(m), "name", "pseudo", "display_name", "displayName");
                if (nested != null && !nested.isBlank()) {
                    return nested;
                }
            }
            if (v instanceof List<?> l) {
                for (Object item : l) {
                    if (item instanceof Map<?, ?> m) {
                        String nested = str(cast(m), "name", "pseudo", "display_name",
                                "displayName");
                        if (nested != null && !nested.isBlank()) {
                            return nested;
                        }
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
        return v == null || v instanceof Map<?, ?> || v instanceof List<?> ? null : asText(v);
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
