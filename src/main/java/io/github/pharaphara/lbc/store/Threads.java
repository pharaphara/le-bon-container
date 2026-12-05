package io.github.pharaphara.lbc.store;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import io.github.pharaphara.lbc.Json;
import io.github.pharaphara.lbc.LbcException;
import io.github.pharaphara.lbc.render.Text;
import io.github.pharaphara.lbc.site.Shapes;

/**
 * Conversations on disk, and the record of everything that was ever sent.
 *
 * <p>Laid out like {@link Store}, on purpose: one folder per conversation, a line
 * per message, and a number handed out the first time a message is seen that never
 * changes afterwards. So "quote message 3 back to them", four exchanges later,
 * still means the same message.
 *
 * <p>It lives in {@code .talk} beside the searches rather than inside one, because
 * a conversation outlives the search that found the ad, and forgetting a search
 * must not take a conversation with it. Three things make that safe, and all three
 * were checked rather than assumed: {@code Store.searches()} and
 * {@code Store.prune()} both skip any directory with no {@code search.json} in it;
 * {@code Store.forget} only ever walks its own slug directory; and
 * {@code Store.slug} turns everything that is not a letter or a digit into a dash
 * and then trims the dashes, so it cannot produce a name that starts with a dot. No
 * search, whatever anyone calls it, can land in here.
 */
public class Threads {

    public static final int SCHEMA = 1;

    /** One stored message. {@code n} never changes once given. */
    public record Message(int n, String key, String at, String side, String body, String seen) {

        public boolean mine() {
            return "you".equals(side);
        }
    }

    public record Added(int fresh, int duplicates, int lastNumber) {
    }

    /**
     * One conversation, as a line of a listing.
     *
     * @param about  the title of the ad, which is how a person tells two
     *               conversations apart
     * @param lastAt when the last message was sent, as the site says it
     */
    public record ThreadInfo(int n, String slug, String who, String adId, String url,
                             int messages, double ageHours, String lastSide, String state,
                             String about, String lastAt) {
    }

    /**
     * One line of the record of what was sent.
     *
     * <p>Written in two halves under one {@code attempt} id: a line before the
     * click and a line after the re-read. An attempt with no outcome beside it is
     * therefore the honest minute of "we clicked and never found out", which is
     * exactly what somebody needs to see after a crash, and exactly what a record
     * rewritten in place would have erased.
     */
    public record Ledger(String at, String attempt, String half, String thread, String adId,
                         String kind, int before, int after, boolean confirmed, String state,
                         String text) {
    }

    private final Path root;

    public Threads(Path dataDir) {
        this.root = dataDir.resolve(".talk");
    }

    public Path root() {
        return root;
    }

    public void ready() {
        try {
            Files.createDirectories(root);
            Path probe = root.resolve(".write-test");
            Files.writeString(probe, "ok");
            Files.delete(probe);
        } catch (IOException e) {
            throw new LbcException(LbcException.Kind.DISK,
                    "cannot write in " + root + ": " + e,
                    "the data volume is probably not mounted; check the compose file");
        }
    }

    public Path dir(String slug, boolean create) {
        Path d = root.resolve(Store.slug(slug));
        if (create) {
            ready();
            try {
                Files.createDirectories(d);
            } catch (IOException e) {
                throw new LbcException(LbcException.Kind.DISK, "cannot create " + d + ": " + e);
            }
        }
        return d;
    }

    public boolean exists(String slug) {
        return Files.isRegularFile(dir(slug, false).resolve("thread.json"));
    }

    // ------------------------------------------------------------------ identity

    /**
     * A stable identity for a message the site gave no id to.
     *
     * <p>Who, when and what, digested. It has to be stable across two readings of
     * the same page or a message would be renumbered on every refresh, and the one
     * promise this store makes is that a number does not move. Squeezed first,
     * because a rendered page and a data call disagree about whitespace and agree
     * about everything else.
     */
    public static String key(String side, String at, String body) {
        return sha1(side + "\t" + at + "\t" + Text.squeeze(body)).substring(0, 16);
    }

    static String keyOf(Shapes.Msg m) {
        return m.key() != null && !m.key().isBlank() ? m.key()
                : key(m.side(), m.at(), m.body());
    }

    private static String sha1(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ metadata

    public Map<String, Object> meta(String slug) {
        Path f = dir(slug, false).resolve("thread.json");
        if (!Files.isRegularFile(f)) {
            throw new LbcException(LbcException.Kind.NOT_FOUND,
                    "no conversation called \"" + slug + "\"",
                    "the threads tool lists the ones on disk");
        }
        return new LinkedHashMap<>(Json.read(f));
    }

    public void writeMeta(String slug, Map<String, Object> meta) {
        Path d = dir(slug, true);
        meta.put("schema", SCHEMA);
        meta.put("updated", Store.now());
        Path tmp = d.resolve("thread.json.tmp");
        try {
            Files.writeString(tmp, Json.pretty(meta));
            Files.move(tmp, d.resolve("thread.json"),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new LbcException(LbcException.Kind.DISK, "cannot write " + d + ": " + e);
        }
    }

    public Map<String, Object> create(String slug, Map<String, Object> seed) {
        Map<String, Object> meta = exists(slug) ? meta(slug) : new LinkedHashMap<>();
        meta.putIfAbsent("created", Store.now());
        seed.forEach((k, v) -> {
            if (v != null) {
                meta.put(k, v);
            }
        });
        writeMeta(slug, meta);
        return meta;
    }

    public String current() {
        Path f = root.resolve(".current");
        if (!Files.isRegularFile(f)) {
            return null;
        }
        String s = Json.readString(f).trim();
        return s.isEmpty() ? null : s;
    }

    public void setCurrent(String slug) {
        ready();
        try {
            Files.writeString(root.resolve(".current"), Store.slug(slug));
        } catch (IOException e) {
            throw new LbcException(LbcException.Kind.DISK, "cannot write .current: " + e);
        }
    }

    /** The name given, else the last conversation read. Never a guess. */
    public String resolve(String slug) {
        String s = slug == null || slug.isBlank() ? current() : Store.slug(slug);
        if (s == null) {
            throw new LbcException(LbcException.Kind.NOT_FOUND,
                    "no conversation in progress",
                    "the threads tool lists what is on disk");
        }
        return s;
    }

    // ------------------------------------------------------------------ which conversation

    /**
     * A conversation's number, handed out once and never moved.
     *
     * <p>Same promise as an ad's number, and for the same reason. A mailbox is
     * listed newest first, so a position in that list means something different
     * every time somebody writes to you, and "reply in conversation 2" would quietly
     * become a different conversation between reading it and answering it. So the
     * number is written down the first time the conversation is seen and read back
     * afterwards.
     */
    public int numberFor(String slug) {
        String wanted = Store.slug(slug);
        Map<String, Integer> known = convoIndex();
        Integer had = known.get(wanted);
        if (had != null) {
            return had;
        }
        int next = known.values().stream().mapToInt(Integer::intValue).max().orElse(0) + 1;
        ready();
        Lines.append(root.resolve("convos.tsv"), List.of(next + "\t" + wanted));
        return next;
    }

    /**
     * The number a conversation already has, or zero.
     *
     * <p>Reads and only reads, which is the difference that matters: listing the
     * conversations happens inside {@code status}, and a tool somebody calls to find
     * out why something is broken must not be the tool that writes to a directory
     * that may well be the broken thing.
     */
    public int numberOf(String slug) {
        Integer had = convoIndex().get(Store.slug(slug));
        return had == null ? 0 : had;
    }

    /**
     * Give a number to any conversation on disk that has none.
     *
     * <p>Called where a write is expected and never from a listing. It exists for
     * conversations stored before there was a registry to put them in.
     */
    public void numberTheRest() {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> kids = Files.list(root)) {
            for (Path d : kids.sorted().toList()) {
                if (Files.isRegularFile(d.resolve("thread.json"))) {
                    numberFor(d.getFileName().toString());
                }
            }
        } catch (IOException e) {
            throw new LbcException(LbcException.Kind.DISK, "cannot list " + root + ": " + e);
        }
    }

    public Map<String, Integer> convoIndex() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String line : Lines.readIfThere(root.resolve("convos.tsv"))) {
            int tab = line.indexOf('\t');
            if (tab <= 0) {
                continue;
            }
            try {
                out.put(line.substring(tab + 1), Integer.parseInt(line.substring(0, tab)));
            } catch (NumberFormatException ignored) {
                // A damaged line is not worth losing the index over.
            }
        }
        return out;
    }

    /**
     * The conversation the site calls by this id, if it is already on disk.
     *
     * <p>The id is the one thing about a conversation that does not change. Its
     * folder is named after the person, for somebody browsing the disk, and a name
     * can arrive late or change.
     */
    public Optional<String> byId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return where(meta -> id.equals(str(meta.get("id"))));
    }

    /**
     * A conversation opened from here about this ad, that the site has not named yet.
     *
     * <p>A first message is written from the ad's page, before the conversation has
     * an id of its own. When the mailbox later lists it, this is how the two are
     * known to be one: same ad, and no id on the one on disk.
     */
    public Optional<String> openedAbout(String adId) {
        if (adId == null || adId.isBlank()) {
            return Optional.empty();
        }
        return where(meta -> adId.equals(str(meta.get("adId"))) && meta.get("id") == null);
    }

    private Optional<String> where(java.util.function.Predicate<Map<String, Object>> test) {
        if (!Files.isDirectory(root)) {
            return Optional.empty();
        }
        try (Stream<Path> kids = Files.list(root)) {
            for (Path d : kids.sorted().toList()) {
                Path f = d.resolve("thread.json");
                if (!Files.isRegularFile(f)) {
                    continue;
                }
                try {
                    if (test.test(Json.read(f))) {
                        return Optional.of(d.getFileName().toString());
                    }
                } catch (RuntimeException ignored) {
                    // One damaged file does not hide the others.
                }
            }
        } catch (IOException e) {
            throw new LbcException(LbcException.Kind.DISK, "cannot list " + root + ": " + e);
        }
        return Optional.empty();
    }

    /** The conversation a number or a slug means, or nothing. */
    public Optional<String> find(String target) {
        String t = target == null ? "" : target.trim();
        if (t.isEmpty()) {
            return Optional.empty();
        }
        for (Map.Entry<String, Integer> e : convoIndex().entrySet()) {
            if (String.valueOf(e.getValue()).equals(t)) {
                return Optional.of(e.getKey());
            }
        }
        String slug = Store.slug(t);
        return exists(slug) ? Optional.of(slug) : Optional.empty();
    }

    // ------------------------------------------------------------------ messages

    /** Message key to stable number. */
    public Map<String, Integer> index(String slug) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String line : Lines.readIfThere(dir(slug, false).resolve("seen.tsv"))) {
            int tab = line.indexOf('\t');
            if (tab <= 0) {
                continue;
            }
            try {
                out.put(line.substring(tab + 1), Integer.parseInt(line.substring(0, tab)));
            } catch (NumberFormatException ignored) {
                // A damaged line is not worth losing the index over.
            }
        }
        return out;
    }

    /** Number what is new, leave what was already numbered exactly where it was. */
    public Added add(String slug, List<Shapes.Msg> msgs) {
        Path d = dir(slug, true);
        Map<String, Integer> seen = index(slug);
        int number = seen.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        List<String> fresh = new ArrayList<>();
        List<String> seenRows = new ArrayList<>();
        int duplicates = 0;

        for (Shapes.Msg m : msgs) {
            String key = keyOf(m);
            if (seen.containsKey(key)) {
                duplicates++;
                continue;
            }
            number++;
            seen.put(key, number);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("n", number);
            row.put("key", key);
            row.put("at", m.at());
            row.put("side", m.side());
            row.put("body", m.body());
            row.put("seen", Store.now());
            fresh.add(Json.write(row));
            seenRows.add(number + "\t" + key);
        }
        Lines.append(d.resolve("messages.jsonl"), fresh);
        Lines.append(d.resolve("seen.tsv"), seenRows);
        return new Added(fresh.size(), duplicates, number);
    }

    /**
     * The conversation as the site last gave it whole.
     *
     * <p>Every message ever seen stays in {@code messages.jsonl}, because that file
     * only grows. What is shown, and what is counted, is the part of it the site's
     * last complete reading still held. The count is what a reply is checked
     * against, so it has to be the site's and not a tally of everything that ever
     * passed through here: a message the site no longer has, or one that was written
     * down twice, must not make the conversation look longer than it is.
     */
    public List<Message> load(String slug) {
        List<Message> out = new ArrayList<>();
        java.util.Set<String> live = liveKeys(slug);
        for (String line : Lines.readIfThere(dir(slug, false).resolve("messages.jsonl"))) {
            Message m = parse(line);
            if (m != null && (live == null || live.contains(m.key()))) {
                out.add(m);
            }
        }
        out.sort(Comparator.comparingInt(Message::n));
        return out;
    }

    /** Write down which messages the site's last complete reading held. */
    public void live(String slug, List<Shapes.Msg> msgs) {
        Path d = dir(slug, true);
        List<String> keys = new ArrayList<>();
        for (Shapes.Msg m : msgs) {
            keys.add(keyOf(m));
        }
        Path tmp = d.resolve("live.txt.tmp");
        try {
            Files.write(tmp, keys, StandardCharsets.UTF_8);
            Files.move(tmp, d.resolve("live.txt"),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new LbcException(LbcException.Kind.DISK, "cannot write " + d + ": " + e);
        }
    }

    /** The keys of the last complete reading, or null when there has been none. */
    private java.util.Set<String> liveKeys(String slug) {
        Path f = dir(slug, false).resolve("live.txt");
        if (!Files.isRegularFile(f)) {
            return null;
        }
        return new java.util.HashSet<>(Lines.read(f));
    }

    private static Message parse(String line) {
        try {
            Map<String, Object> row = Json.object(line);
            Double n = Ads.num(row.get("n"));
            if (n == null) {
                return null;
            }
            return new Message(n.intValue(), str(row.get("key")), str(row.get("at")),
                    str(row.get("side")), row.get("body") == null ? ""
                    : String.valueOf(row.get("body")), str(row.get("seen")));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public Optional<Message> byNumber(String slug, String target) {
        String t = target == null ? "" : target.trim();
        for (Message m : load(slug)) {
            if (String.valueOf(m.n()).equals(t) || t.equals(m.key())) {
                return Optional.of(m);
            }
        }
        return Optional.empty();
    }

    // ------------------------------------------------------------------ the record

    /** Add one half of one attempt. Never rewrites, never reorders. */
    public void journal(Ledger row) {
        ready();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("at", row.at() == null ? Store.now() : row.at());
        out.put("attempt", row.attempt());
        out.put("half", row.half());
        out.put("thread", row.thread());
        out.put("adId", row.adId());
        out.put("kind", row.kind());
        out.put("before", row.before());
        out.put("after", row.after());
        out.put("confirmed", row.confirmed());
        out.put("state", row.state());
        // Never clipped. The exact words are the whole leverage of a negotiation,
        // and a shortened record of what you told a stranger is not a record.
        out.put("text", row.text());
        Lines.append(root.resolve("sent.jsonl"), List.of(Json.write(out)));
    }

    public List<Ledger> sent(int limit) {
        List<Ledger> out = new ArrayList<>();
        for (String line : Lines.readIfThere(root.resolve("sent.jsonl"))) {
            try {
                Map<String, Object> row = Json.object(line);
                out.add(new Ledger(str(row.get("at")), str(row.get("attempt")),
                        str(row.get("half")), str(row.get("thread")), str(row.get("adId")),
                        str(row.get("kind")), intOf(row.get("before")), intOf(row.get("after")),
                        Boolean.TRUE.equals(row.get("confirmed")), str(row.get("state")),
                        row.get("text") == null ? "" : String.valueOf(row.get("text"))));
            } catch (RuntimeException ignored) {
                // One damaged line does not hide the rest of the record.
            }
        }
        int from = limit <= 0 || limit >= out.size() ? 0 : out.size() - limit;
        return out.subList(from, out.size());
    }

    /** Attempts with no outcome written beside them: clicked, never found out. */
    public List<Ledger> unresolved() {
        Map<String, Ledger> opened = new LinkedHashMap<>();
        for (Ledger l : sent(0)) {
            if ("attempt".equals(l.half())) {
                opened.put(l.attempt(), l);
            } else {
                opened.remove(l.attempt());
            }
        }
        return new ArrayList<>(opened.values());
    }

    // ------------------------------------------------------------------ the cap

    /**
     * How many conversations were opened today.
     *
     * <p>Counted from the lines of a file that only ever grows, and never stored as
     * a number. A derived count cannot drift, cannot be double counted by a crash
     * between two writes, and survives a restart for free because the file IS the
     * counter. Exactly the reasoning that makes {@code seen.tsv} the numbering
     * rather than a cache of it.
     */
    public int openedToday() {
        String today = LocalDate.now().toString();
        int n = 0;
        for (String line : Lines.readIfThere(root.resolve("opened.tsv"))) {
            if (line.startsWith(today + "\t")) {
                n++;
            }
        }
        return n;
    }

    /** Whether this ad was ever written about. A second message is a reply. */
    public boolean everOpened(String adId) {
        if (adId == null || adId.isBlank()) {
            return false;
        }
        for (String line : Lines.readIfThere(root.resolve("opened.tsv"))) {
            String[] bits = line.split("\t");
            if (bits.length >= 3 && bits[2].equals(adId.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Write down that a conversation was opened.
     *
     * <p>Called on the attempt and not on the confirmation. A message that may have
     * reached a stranger counts as one that did: counting the other way round would
     * hand back a free attempt every time a confirmation was missed, which is the
     * one direction this must not lean.
     */
    public void noteOpened(String adId, String slug) {
        ready();
        Lines.append(root.resolve("opened.tsv"), List.of(LocalDate.now() + "\t"
                + LocalTime.now().withNano(0) + "\t" + (adId == null ? "" : adId)
                + "\t" + slug));
    }

    // ------------------------------------------------------------------ housekeeping

    public List<ThreadInfo> threads() {
        List<ThreadInfo> out = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return out;
        }
        try (Stream<Path> kids = Files.list(root)) {
            for (Path d : kids.sorted().toList()) {
                Path f = d.resolve("thread.json");
                if (!Files.isRegularFile(f)) {
                    continue;
                }
                Map<String, Object> meta;
                try {
                    meta = Json.read(f);
                } catch (RuntimeException e) {
                    continue;
                }
                String slug = d.getFileName().toString();
                List<Message> msgs = load(slug);
                double age = (System.currentTimeMillis() - Files.getLastModifiedTime(f).toMillis())
                        / 3_600_000.0;
                out.add(new ThreadInfo(numberOf(slug), slug, str(meta.get("who")),
                        str(meta.get("adId")), str(meta.get("url")), msgs.size(),
                        Math.round(age * 10) / 10.0,
                        msgs.isEmpty() ? null : msgs.get(msgs.size() - 1).side(),
                        str(meta.get("state")), str(meta.get("about")),
                        str(meta.get("lastAt"))));
            }
        } catch (IOException e) {
            throw new LbcException(LbcException.Kind.DISK, "cannot list " + root + ": " + e);
        }
        // Most recently spoken in first, by the site's own stamp, which sorts as text.
        // When a conversation has none, by when it was last read here.
        out.sort(Comparator.comparing((ThreadInfo t) -> t.lastAt() == null ? "" : t.lastAt())
                .reversed().thenComparingDouble(ThreadInfo::ageHours));
        return out;
    }

    /** Where the one-off measurements go, so nothing is written into the image. */
    public Path note(String name, String body) {
        ready();
        Path f = root.resolve(name);
        try {
            Files.writeString(f, body);
        } catch (IOException e) {
            throw new LbcException(LbcException.Kind.DISK, "cannot write " + f + ": " + e);
        }
        return f;
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private static int intOf(Object v) {
        Double d = Ads.num(v);
        return d == null ? 0 : d.intValue();
    }
}
