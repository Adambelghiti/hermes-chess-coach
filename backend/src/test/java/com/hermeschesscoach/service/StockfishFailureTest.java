package com.hermeschesscoach.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StockfishFailureTest {

    private static final String FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldDistinguishWatchdogTimeoutAndDestroyHungProcess(boolean multiPv) throws Exception {
        Process process = mock(Process.class);
        CountDownLatch destroyed = new CountDownLatch(1);
        InputStream blockedOutput = new InputStream() {
            @Override
            public int read() throws IOException {
                try {
                    if (!destroyed.await(5, TimeUnit.SECONDS)) {
                        throw new IOException("Watchdog did not terminate process");
                    }
                    return -1;
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IOException(exception);
                }
            }
        };
        when(process.getInputStream()).thenReturn(blockedOutput);
        when(process.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        when(process.destroyForcibly()).thenAnswer(invocation -> {
            destroyed.countDown();
            return process;
        });
        when(process.waitFor(2, TimeUnit.SECONDS)).thenReturn(true);
        StockfishService service = serviceFor(process);

        assertThrows(EngineTimeoutException.class, () -> {
            if (multiPv) {
                service.evaluateMultiPv(FEN, 10, 3);
            } else {
                service.evaluate(FEN, 10);
            }
        });
        verify(process).destroyForcibly();
        verify(process).waitFor(2, TimeUnit.SECONDS);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldTranslateMalformedEngineOutputIntoIoFailure(boolean multiPv) throws Exception {
        Process process = mock(Process.class);
        String output = "uciok\nreadyok\ninfo depth invalid score cp 20 pv e2e4\nbestmove e2e4\n";
        when(process.getInputStream()).thenReturn(
                new ByteArrayInputStream(output.getBytes(StandardCharsets.UTF_8)));
        when(process.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        when(process.waitFor(2, TimeUnit.SECONDS)).thenReturn(true);
        StockfishService service = serviceFor(process);

        IOException exception = assertThrows(IOException.class, () -> {
            if (multiPv) {
                service.evaluateMultiPv(FEN, 10, 3);
            } else {
                service.evaluate(FEN, 10);
            }
        });
        assertFalse(exception instanceof EngineTimeoutException);
        verify(process).waitFor(2, TimeUnit.SECONDS);
    }

    private StockfishService serviceFor(Process process) {
        return new StockfishService("unused", 100) {
            @Override
            protected Process startEngine() {
                return process;
            }
        };
    }
}
