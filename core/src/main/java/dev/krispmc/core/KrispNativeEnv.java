package dev.krispmc.core;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Java 25 FFM bindings to libc {@code setenv}, {@code unsetenv}, and {@code getenv}
 * for updating the live process environment before {@code VK.create()}.
 */
public final class KrispNativeEnv {
    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup LOOKUP = LINKER.defaultLookup();

    private static final MethodHandle SETENV = LINKER.downcallHandle(
            LOOKUP.find("setenv").orElseThrow(() -> new UnsatisfiedLinkError("setenv not found")),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT)
    );

    private static final MethodHandle UNSETENV = LINKER.downcallHandle(
            LOOKUP.find("unsetenv").orElseThrow(() -> new UnsatisfiedLinkError("unsetenv not found")),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS)
    );

    private static final MethodHandle GETENV = LINKER.downcallHandle(
            LOOKUP.find("getenv").orElseThrow(() -> new UnsatisfiedLinkError("getenv not found")),
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS)
    );

    private KrispNativeEnv() {
    }

    public static void setenv(String name, String value) {
        setenv(name, value, StandardCharsets.UTF_8);
    }

    private static void setenv(String name, String value, Charset charset) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(value, "value");
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment cName = arena.allocateFrom(name);
            MemorySegment cValue = arena.allocateFrom(value, charset);
            int rc = (int) SETENV.invokeExact(cName, cValue, 1);
            if (rc != 0) {
                throw new NativeEnvironmentException("setenv(" + name + ") failed with code " + rc);
            }
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new AssertionError("Unexpected checked exception from setenv", t);
        }
    }

    public static void unsetenv(String name) {
        Objects.requireNonNull(name, "name");
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment cName = arena.allocateFrom(name);
            int rc = (int) UNSETENV.invokeExact(cName);
            if (rc != 0) {
                throw new NativeEnvironmentException("unsetenv(" + name + ") failed with code " + rc);
            }
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new AssertionError("Unexpected checked exception from unsetenv", t);
        }
    }

    public static String getenv(String name) {
        return getenv(name, StandardCharsets.UTF_8);
    }

    // Keep every original byte, even when the inherited value is not valid UTF-8.
    static String snapshot(String name) {
        return getenv(name, StandardCharsets.ISO_8859_1);
    }

    static void restore(String name, String value) {
        if (value == null) {
            unsetenv(name);
        } else {
            setenv(name, value, StandardCharsets.ISO_8859_1);
        }
    }

    private static String getenv(String name, Charset charset) {
        Objects.requireNonNull(name, "name");
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment cName = arena.allocateFrom(name);
            MemorySegment result = (MemorySegment) GETENV.invokeExact(cName);
            if (result.equals(MemorySegment.NULL)) {
                return null;
            }
            return result.reinterpret(Long.MAX_VALUE).getString(0, charset);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new AssertionError("Unexpected checked exception from getenv", t);
        }
    }

    static final class NativeEnvironmentException extends IllegalStateException {
        private NativeEnvironmentException(String message) {
            super(message);
        }
    }
}
