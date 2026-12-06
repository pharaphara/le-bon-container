package io.github.pharaphara.lbc.browser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.function.LongPredicate;
import java.util.stream.Stream;

/**
 * The node runtime the library unpacks, and the ones it leaves behind.
 *
 * <p>Playwright carries a node runtime in a jar and unpacks it every time it
 * starts, into a new directory with a random name. In the system's temp directory
 * that is somebody else's problem. This application points it at a directory of
 * its own instead, so that a system which empties its temp directory does not
 * make it unpack again mid session, and a directory of its own is nobody's problem
 * but ours.
 *
 * <p>Measured on a container that had been restarted ten times in an evening: ten
 * runtimes, 135 MB each, 1.4 GB that nothing was ever going to remove. On a
 * desktop the same thing lands in the user's own data directory, once per launch.
 * The comment on the code that set this up said the unpacking happened once. It
 * happened every time, and what happened once was the choice of where to pile them.
 *
 * <p>So each start removes the runtimes no living process owns, and puts its name
 * on its own. A runtime is only removed when it is certain nobody is using it,
 * because two copies of this application can share one data directory, which is
 * exactly what two clients starting it over standard input do.
 */
final class Drivers {

    static final String PREFIX = "playwright-java-";
    static final String OWNER = ".owner";

    /** A runtime nobody has claimed is given this long before it counts as abandoned. */
    static final long UNCLAIMED_FOR_MS = 10 * 60 * 1000L;

    private Drivers() {
    }

    /**
     * What the library is told when it starts.
     *
     * <p>Left to itself, the library downloads every browser it knows the first
     * time it starts: Chromium, Firefox and WebKit. Read in its own code, and
     * measured in a container that had been built with Chromium alone: Firefox and
     * WebKit were sitting in its writable layer, some 630 MB fetched on first use
     * for two browsers this application has never opened. On a desktop the same
     * download lands in the user's cache, unasked.
     *
     * <p>When there is already a browser to talk to, which is nearly always, none
     * of it is needed and the library is told not to. When there is none on the
     * machine at all, the library has to launch its own, and that is the one case
     * where its download is left alone: it is where that browser comes from.
     */
    static java.util.Map<String, String> env(boolean thereIsABrowserToTalkTo) {
        return thereIsABrowserToTalkTo
                ? java.util.Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")
                : java.util.Map.of();
    }

    /**
     * Remove the runtimes that belong to nobody. Returns how many went.
     *
     * <p>One with an owner goes when that process is dead. It also goes when the
     * owner is this very process, which looks wrong and is not: this runs before
     * our own runtime is unpacked, so one carrying our number belongs to an earlier
     * life that had the same number. In a container that is every life, since the
     * application is always process seven.
     *
     * <p>One with no owner was left by a version that did not sign them, or by a
     * start that died before it could. It goes once it is old enough that no start
     * can still be in the middle of it.
     */
    static int sweep(Path dir, long ourPid, LongPredicate alive, long now) {
        int gone = 0;
        for (Path runtime : runtimes(dir)) {
            Long owner = ownerOf(runtime);
            boolean abandoned;
            if (owner != null) {
                abandoned = owner == ourPid || !alive.test(owner);
            } else {
                abandoned = now - modified(runtime) > UNCLAIMED_FOR_MS;
            }
            if (abandoned && delete(runtime)) {
                gone++;
            }
        }
        return gone;
    }

    /** Put our name on the runtime that was just unpacked: the newest unsigned one. */
    static void claim(Path dir, long ourPid) {
        Path newest = null;
        for (Path runtime : runtimes(dir)) {
            if (ownerOf(runtime) != null) {
                continue;
            }
            if (newest == null || modified(runtime) > modified(newest)) {
                newest = runtime;
            }
        }
        if (newest == null) {
            return;
        }
        try {
            Files.writeString(newest.resolve(OWNER), String.valueOf(ourPid),
                    StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Unsigned, it will simply be treated as abandoned once it is old, which
            // is only wrong for a session that outlives ten minutes with a twin
            // starting beside it. Not worth failing a start over.
        }
    }

    private static List<Path> runtimes(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> kids = Files.list(dir)) {
            return kids.filter(Files::isDirectory)
                    .filter(p -> p.getFileName().toString().startsWith(PREFIX))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static Long ownerOf(Path runtime) {
        Path f = runtime.resolve(OWNER);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            return Long.parseLong(Files.readString(f, StandardCharsets.UTF_8).trim());
        } catch (IOException | NumberFormatException e) {
            return null;
        }
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return Long.MAX_VALUE;
        }
    }

    private static boolean delete(Path runtime) {
        try (Stream<Path> all = Files.walk(runtime)) {
            for (Path p : all.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
            return true;
        } catch (IOException e) {
            // In use after all, or not ours to remove. Left for the next start.
            return false;
        }
    }
}
