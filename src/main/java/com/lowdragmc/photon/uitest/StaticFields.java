package com.lowdragmc.photon.uitest;

/** Reads a private static field, the static counterpart of {@code TestContext#getField}. */
final class StaticFields {
    private StaticFields() {
    }

    @SuppressWarnings("unchecked")
    static <T> T get(Class<?> owner, String name) {
        try {
            var field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return (T) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read " + owner.getName() + "." + name, e);
        }
    }
}
