package org.lwjgl.system;

/**
 * Test-only stub matching LWJGL 3's {@code Configuration<T>} API for reflective unit tests.
 */
public final class Configuration<T> {
    public static final Configuration<String> VULKAN_LIBRARY_NAME = new Configuration<>();

    private T value;
    private Runnable beforeNextGet;
    private Runnable afterNextSet;

    public T get() {
        Runnable callback = beforeNextGet;
        beforeNextGet = null;
        if (callback != null) {
            callback.run();
        }
        return value;
    }

    public void beforeNextGet(Runnable callback) {
        beforeNextGet = callback;
    }

    public void set(T value) {
        this.value = value;
        Runnable callback = afterNextSet;
        afterNextSet = null;
        if (callback != null) {
            callback.run();
        }
    }

    public void afterNextSet(Runnable callback) {
        afterNextSet = callback;
    }
}
