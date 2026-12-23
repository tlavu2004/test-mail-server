package io.github.tlavu2004.testmailserver.cli;

import java.io.PrintStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.nio.charset.StandardCharsets;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/** Writes localized help and diagnostics without changing the shell's code page. */
public final class CliOutput {
    private static final int STD_OUTPUT_HANDLE = -11;
    private static final int STD_ERROR_HANDLE = -12;

    private CliOutput() {
    }

    /**
     * Writes localized text to the given stream.
     *
     * @param stream destination output stream
     * @param text text to write
     */
    public static void write(PrintStream stream, CharSequence text) {
        String value = text.toString();
        if (System.getProperty("os.name").startsWith("Windows")
            && CliOutput.class.getModule().isNativeAccessEnabled()
            && writeConsole(stream == System.err ? STD_ERROR_HANDLE : STD_OUTPUT_HANDLE, value)) {
            return;
        }
        stream.writeBytes(value.getBytes(StandardCharsets.UTF_8));
        stream.flush();
    }

    // WriteConsoleW accepts UTF-16 code units regardless of the console's active code page.
    // It fails for redirected handles, which must receive UTF-8 bytes instead.
    @SuppressWarnings("restricted") // Guarded by Module.isNativeAccessEnabled() at the call site.
    private static boolean writeConsole(int descriptor, String text) {
        try (var arena = Arena.ofConfined()) {
            var kernel = SymbolLookup.libraryLookup("kernel32.dll", arena);
            var linker = Linker.nativeLinker();
            var getHandle = linker.downcallHandle(kernel.findOrThrow("GetStdHandle"),
                FunctionDescriptor.of(ADDRESS, JAVA_INT));
            var write = linker.downcallHandle(kernel.findOrThrow("WriteConsoleW"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS));
            var handle = (MemorySegment) getHandle.invokeExact(descriptor);
            var buffer = arena.allocateFrom(text, StandardCharsets.UTF_16LE);
            var written = arena.allocate(JAVA_INT);
            return (int) write.invokeExact(handle, buffer, text.length(), written, MemorySegment.NULL) != 0;
        } catch (Error error) {
            throw error;
        } catch (Throwable unavailable) {
            // MethodHandle.invokeExact declares Throwable. Preserve output if the API is unavailable.
            return false;
        }
    }
}
