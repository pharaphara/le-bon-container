package io.github.pharaphara.lbc.browser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The runtimes the library leaves behind are removed, and only those.
 *
 * <p>Measured on a container restarted ten times in an evening: ten unpacked
 * runtimes, 135 MB each, that nothing was ever going to remove. The two directions
 * this can go wrong are both here. Remove too little and a data directory grows by
 * a runtime per start for ever. Remove too much and a second copy of the
 * application, sharing the directory, has its runtime pulled out from under it.
 */
class DriversTest {

    private static final long NOW = 1_800_000_000_000L;
    private static final long OURS = 7;

    @TempDir
    Path dir;

    private Path runtime(String name, Long owner, long ageMs) throws IOException {
        Path r = dir.resolve(Drivers.PREFIX + name);
        Files.createDirectories(r.resolve("package"));
        Files.writeString(r.resolve("package/node"), "not really node");
        if (owner != null) {
            Files.writeString(r.resolve(Drivers.OWNER), String.valueOf(owner));
        }
        Files.setLastModifiedTime(r, FileTime.fromMillis(NOW - ageMs));
        return r;
    }

    @Test
    void aRuntimeWhoseOwnerIsDeadIsRemoved() throws IOException {
        Path dead = runtime("dead", 4242L, 60_000);
        Path alive = runtime("alive", 99L, 60_000);
        int gone = Drivers.sweep(dir, OURS, pid -> pid == 99L, NOW);
        assertEquals(1, gone);
        assertFalse(Files.exists(dead));
        assertTrue(Files.exists(alive),
                "a second copy of the application can share this directory, and its"
                        + " runtime must not be pulled out from under it");
    }

    @Test
    void aRuntimeCarryingOurOwnNumberIsFromAnEarlierLife() throws IOException {
        // In a container the application is always the same process number, so every
        // runtime left by every earlier start carries the number of the one that is
        // starting now. This runs before our own is unpacked, so one with our number
        // cannot be ours.
        Path earlier = runtime("earlier", OURS, 1_000);
        int gone = Drivers.sweep(dir, OURS, pid -> true, NOW);
        assertEquals(1, gone);
        assertFalse(Files.exists(earlier));
    }

    @Test
    void anUnsignedRuntimeGoesOnlyOnceItIsOld() throws IOException {
        // Left by a version that did not sign them, or by a start that died first.
        Path old = runtime("old", null, Drivers.UNCLAIMED_FOR_MS + 1_000);
        Path fresh = runtime("fresh", null, 5_000);
        int gone = Drivers.sweep(dir, OURS, pid -> true, NOW);
        assertEquals(1, gone);
        assertFalse(Files.exists(old));
        assertTrue(Files.exists(fresh),
                "another start may be in the middle of unpacking this one right now");
    }

    @Test
    void nothingElseInTheDirectoryIsTouched() throws IOException {
        Files.writeString(dir.resolve("notes.txt"), "mine");
        Files.createDirectories(dir.resolve("something-else"));
        runtime("dead", 4242L, 60_000);
        Drivers.sweep(dir, OURS, pid -> false, NOW);
        assertTrue(Files.exists(dir.resolve("notes.txt")));
        assertTrue(Files.exists(dir.resolve("something-else")));
    }

    @Test
    void theNewestUnsignedRuntimeIsSignedAsOurs() throws IOException {
        Path older = runtime("older", null, 30_000);
        Path newest = runtime("newest", null, 1_000);
        Path taken = runtime("taken", 99L, 500);
        Drivers.claim(dir, OURS);
        assertEquals("7", Files.readString(newest.resolve(Drivers.OWNER)));
        assertFalse(Files.exists(older.resolve(Drivers.OWNER)));
        assertEquals("99", Files.readString(taken.resolve(Drivers.OWNER)),
                "one that somebody else signed stays theirs");
    }

    @Test
    void tenStartsLeaveOneRuntimeAndNotTen() throws IOException {
        // The measurement, replayed. Each start sweeps, unpacks, signs.
        for (int start = 0; start < 10; start++) {
            Drivers.sweep(dir, OURS, pid -> true, NOW + start * 60_000L);
            Path unpacked = dir.resolve(Drivers.PREFIX + "start-" + start);
            Files.createDirectories(unpacked);
            Files.setLastModifiedTime(unpacked, FileTime.fromMillis(NOW + start * 60_000L));
            Drivers.claim(dir, OURS);
        }
        try (var kids = Files.list(dir)) {
            assertEquals(1, kids.count(), "ten starts, one runtime on disk");
        }
    }

    @Test
    void noBrowserIsDownloadedWhenThereIsAlreadyOneToTalkTo() {
        // Left to itself the library fetches Chromium, Firefox and WebKit the first
        // time it starts. Measured in a container built with Chromium alone: 630 MB
        // of the other two in its writable layer, for browsers never opened.
        assertEquals("1", Drivers.env(true).get("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD"));
    }

    @Test
    void aMachineWithNoBrowserAtAllStillGetsOne() {
        // The one case where the library has to launch its own, and its download is
        // where that browser comes from. Switching it off here would leave a machine
        // with nothing to open.
        assertTrue(Drivers.env(false).isEmpty());
    }

    @Test
    void aDirectoryThatIsNotThereIsNotAProblem() {
        assertEquals(0, Drivers.sweep(dir.resolve("absent"), OURS, pid -> true, NOW));
        Drivers.claim(dir.resolve("absent"), OURS);
    }
}
