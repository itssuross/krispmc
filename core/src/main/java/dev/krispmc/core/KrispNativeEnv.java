package dev.krispmc.core;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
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
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(value, "value");
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment cName = arena.allocateFrom(name);
            MemorySegment cValue = arena.allocateFrom(value);
            int rc = (int) SETENV.invokeExact(cName, cValue, 1);
            if (rc != 0) {
                throw new IllegalStateException("setenv(" + name + ") failed with code " + rc);
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to invoke native setenv for " + name, t);
        }
    }

    public static void unsetenv(String name) {
        Objects.requireNonNull(name, "name");
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment cName = arena.allocateFrom(name);
            int rc = (int) UNSETENV.invokeExact(cName);
            if (rc != 0) {
                throw new IllegalStateException("unsetenv(" + name + ") failed with code " + rc);
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to invoke native unsetenv for " + name, t);
        }
    }

    public static String getenv(String name) {
        Objects.requireNonNull(name, "name");
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment cName = arena.allocateFrom(name);
            MemorySegment result = (MemorySegment) GETENV.invokeExact(cName);
            if (result.equals(MemorySegment.NULL)) {
                return null;
            }
            return result.reinterpret(Long.MAX_VALUE).getString(0);
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to invoke native getenv for " + name, t);
        }
    }
}
