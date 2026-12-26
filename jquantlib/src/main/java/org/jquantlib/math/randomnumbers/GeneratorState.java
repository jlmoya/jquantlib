package org.jquantlib.math.randomnumbers;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;

/** Fallback for user-defined value types without a specialized state copy. */
final class GeneratorState {
    private GeneratorState() {}

    static <T extends Serializable> T copy(final T source, final Class<T> type) {
        final var bytes = new ByteArrayOutputStream();
        try {
            try (var output = new ObjectOutputStream(bytes)) {
                output.writeObject(source);
            }
            try (var input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                return type.cast(input.readObject());
            }
        } catch (final IOException | ClassNotFoundException e) {
            throw new IllegalArgumentException("Provide a copy() implementation for " + source.getClass().getName(), e);
        }
    }
}
