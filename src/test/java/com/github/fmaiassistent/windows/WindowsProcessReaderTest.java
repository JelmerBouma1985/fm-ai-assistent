package com.github.fmaiassistent.windows;

import com.sun.jna.Memory;
import com.sun.jna.Pointer;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import static org.assertj.core.api.Assertions.*;

@EnabledOnOs(OS.WINDOWS)
class WindowsProcessReaderTest {
    @Test void repeatedSmallAndLargeReadsSurviveFailuresAndReleaseTheirBuffers() throws Exception {
        try (var memory = new Memory(2 * 1024 * 1024);
             var reader = new WindowsProcessReader((int) ProcessHandle.current().pid())) {
            long address = Pointer.nativeValue(memory);
            memory.setMemory(0, memory.size(), (byte) 7);
            for (int i = 0; i < 100; i++) assertThat(reader.readU8(address)).isEqualTo(7);
            assertThatThrownBy(() -> reader.readBytes(0, 8)).isInstanceOf(IOException.class);
            memory.setLong(0, 1234);
            assertThat(reader.readU64(address)).isEqualTo(1234);
            assertThat(reader.readBytes(address, (int) memory.size())).hasSize((int) memory.size());
            assertThatThrownBy(() -> reader.readBytes(0, (int) memory.size())).isInstanceOf(IOException.class);
            assertThat(reader.readU64(address)).isEqualTo(1234);
            reader.close();
            assertThatThrownBy(() -> reader.readU8(address)).isInstanceOf(IOException.class).hasMessageContaining("closed");
        }
    }
}
