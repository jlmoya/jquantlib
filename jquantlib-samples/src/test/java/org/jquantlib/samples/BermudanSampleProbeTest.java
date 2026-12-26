/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.samples;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.jquantlib.SavedSettings;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class BermudanSampleProbeTest {

    private static JSONArray defaultExample() throws IOException {
        for (Path p = Path.of("").toAbsolutePath(); p != null; p = p.getParent()) {
            final Path file = p.resolve("migration-harness/references/samples/example_outputs.json");
            if (Files.isRegularFile(file)) {
                for (final Object item : new JSONObject(Files.readString(file)).getJSONArray("cases")) {
                    final JSONObject row = (JSONObject) item;
                    if (row.getString("name").equals("BermudanSwaption")) {
                        return row.getJSONArray("expected");
                    }
                }
                throw new AssertionError("missing default BermudanSwaption case");
            }
        }
        throw new IOException("missing sample output reference");
    }

    @Test
    public void pricesWithDefaultTree() throws IOException {
        final JSONArray expected = defaultExample();
        final PrintStream console = System.out;
        final ByteArrayOutputStream text = new ByteArrayOutputStream();
        try (final SavedSettings saved = new SavedSettings();
                final PrintStream output = new PrintStream(text, true, StandardCharsets.UTF_8)) {
            System.setOut(output);
            new BermudanSwaption().run();
        } finally {
            System.setOut(console);
        }
        // Both examples calibrate the same models. The default uses 300 G2 steps for the OTM price.
        final List<String> printed = text.toString(StandardCharsets.UTF_8).lines().toList();
        assertEquals(expected.length(), printed.size());
        int sections = 0;
        for (int i = 0; i < expected.length(); ++i) {
            final String line = expected.getString(i);
            if (line.startsWith("Payer bermudan swaption struck at ")) {
                ++sections;
            }
            if (sections > 0) {
                assertEquals("line " + (i + 1), line, printed.get(i));
            }
        }
        assertEquals(3, sections);
    }
}
