package io.github.pharaphara.lbc.store;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

import io.github.pharaphara.lbc.LbcException;

/**
 * Reading and appending lines, in one place for everything that keeps jsonl.
 *
 * <p>Searches and conversations both store a line per thing, and they have to read
 * it back with exactly the same semantics down to the byte. That is the whole
 * reason this is shared rather than written twice: the note below is a property of
 * the file format, not of one caller.
 */
final class Lines {

    private Lines() {
    }

    /**
     * Read a file line by line.
     *
     * <p>Worth a note: a Java reader splits on newlines only, where some
     * languages also split on U+2028 and friends. Ad descriptions do contain
     * those, and a splitter that honours them cuts a json line in half and loses
     * the ad in silence. Jackson escapes carriage returns inside strings, so this
     * stays safe both ways.
     */
    static List<String> read(Path f) {
        List<String> out = new ArrayList<>();
        try (BufferedReader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.isBlank()) {
                    out.add(line);
                }
            }
        } catch (IOException e) {
            throw new LbcException(LbcException.Kind.DISK, "cannot read " + f + ": " + e);
        }
        return out;
    }

    /** The lines, or none at all when the file is not there yet. */
    static List<String> readIfThere(Path f) {
        return Files.isRegularFile(f) ? read(f) : new ArrayList<>();
    }

    /**
     * Add lines to the end, creating the file if it is not there.
     *
     * <p>Append and never rewrite, wherever what is being written is a record of
     * something that happened. A file that can be rewritten cannot answer what it
     * actually said.
     */
    static void append(Path f, List<String> rows) {
        if (rows.isEmpty()) {
            return;
        }
        try (BufferedWriter w = Files.newBufferedWriter(f, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            for (String row : rows) {
                w.write(row);
                w.newLine();
            }
        } catch (IOException e) {
            throw new LbcException(LbcException.Kind.DISK, "cannot append to " + f + ": " + e);
        }
    }
}
