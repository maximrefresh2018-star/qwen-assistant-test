package com.henry.assistant;
import org.junit.Test;
import static org.junit.Assert.*;
public class VoiceLogicTest {
    @Test public void exactWake() {
        assertTrue(VoiceLogic.hasWake("Эй, Джарвис!"));
        assertTrue(VoiceLogic.hasWake("ГЕНРИ"));
        assertTrue(VoiceLogic.hasWake("джар вис"));
        assertFalse(VoiceLogic.hasWake("просто привет"));
        assertFalse(VoiceLogic.hasWake("супергенри"));
        assertFalse(VoiceLogic.hasWake(""));
    }
    @Test public void commandExtraction() {
        assertEquals("как дела",VoiceLogic.afterWake("Эй, Джарвис, как дела?"));
        assertEquals("",VoiceLogic.afterWake("Генри"));
        assertEquals("",VoiceLogic.afterWake("случайная речь"));
    }
}
