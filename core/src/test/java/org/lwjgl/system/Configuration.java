package org.lwjgl.system;

/**
 * Test-only stub matching LWJGL 3's {@code Configuration<T>} API for reflective unit tests.
 */
public final class Configuration<T> {
    public static final Configuration<String> VULKAN_LIBRARY_NAME = new Configuration<>();

    private T value;

    public T get() {
        return value;
    }

    public void set(T value) {
        this.value = value;
    }
}
