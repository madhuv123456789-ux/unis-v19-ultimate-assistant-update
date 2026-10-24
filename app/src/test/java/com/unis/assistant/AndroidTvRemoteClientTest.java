package com.unis.assistant;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Random;

import org.junit.Test;

public class AndroidTvRemoteClientTest {
    @Test
    public void protobufFramesRoundTripAcrossVarintBoundaries() throws Exception {
        Random random = new Random(42);
        for (int size : new int[]{0, 1, 127, 128, 255, 16384}) {
            byte[] message = new byte[size];
            random.nextBytes(message);
            ByteArrayOutputStream framed = new ByteArrayOutputStream();

            AndroidTvRemoteClient.writeFrame(framed, message);

            assertArrayEquals(message,
                    AndroidTvRemoteClient.readFrame(new ByteArrayInputStream(framed.toByteArray())));
        }
    }

    @Test
    public void rejectsIncompleteAndOversizedFrames() throws Exception {
        assertThrows(IOException.class, () ->
                AndroidTvRemoteClient.readFrame(new ByteArrayInputStream(new byte[]{(byte) 0x80})));
        assertThrows(IOException.class, () ->
                AndroidTvRemoteClient.writeFrame(new ByteArrayOutputStream(), new byte[1024 * 1024 + 1]));
    }
}
