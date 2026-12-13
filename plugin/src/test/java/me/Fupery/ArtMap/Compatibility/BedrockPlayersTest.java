package me.Fupery.ArtMap.Compatibility;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BedrockPlayersTest {
    private static final UUID BEDROCK=UUID.randomUUID(), JAVA=UUID.randomUUID();
    public static class Geyser {
        public static Geyser api() { return new Geyser(); }
        public boolean isBedrockPlayer(UUID id) { return BEDROCK.equals(id); }
    }
    public static class Floodgate {
        public static Floodgate getInstance() { return new Floodgate(); }
        public boolean isFloodgatePlayer(UUID id) { return BEDROCK.equals(id); }
    }
    public static class Broken {
        public static Broken api() { throw new IllegalStateException("not enabled"); }
    }
    public static class NotReady {
        public static NotReady api() { return null; }
    }
    @Test void absentAPIsAreOptional() {
        BedrockPlayers players=new BedrockPlayers(name->{throw new ClassNotFoundException(name);});
        assertFalse(players.isBedrock(BEDROCK)); assertFalse(players.isBedrock(JAVA)); assertFalse(players.isBedrock(null));
    }
    @Test void geyserWithoutFloodgateClassifiesOnlyItsOwnConnections() {
        BedrockPlayers players=new BedrockPlayers(name->{if(name.contains("geyser.api"))return Geyser.class;throw new ClassNotFoundException(name);});
        assertTrue(players.isBedrock(BEDROCK)); assertFalse(players.isBedrock(JAVA));
    }
    @Test void backendFloodgateWorksWithoutLocalGeyser() {
        BedrockPlayers players=new BedrockPlayers(name->{if(name.contains("floodgate"))return Floodgate.class;throw new ClassNotFoundException(name);});
        assertTrue(players.isBedrock(BEDROCK)); assertFalse(players.isBedrock(JAVA));
    }
    @Test void brokenAndIncompatibleApisFallBackSafely() {
        assertFalse(new BedrockPlayers(name->Broken.class).isBedrock(BEDROCK));
        assertFalse(new BedrockPlayers(name->String.class).isBedrock(BEDROCK));
        assertFalse(new BedrockPlayers(name->{throw new NoClassDefFoundError("optional");}).isBedrock(BEDROCK));
    }

    @Test void providerDiagnosticsDistinguishNotReadyNoMatchAndReflectionFailure() {
        var late = new BedrockPlayers(name -> name.contains("geyser.api") ? NotReady.class : Floodgate.class);
        assertEquals("Floodgate", late.detect(BEDROCK).provider());
        assertEquals("Geyser=not ready; Floodgate=no match", late.detect(JAVA).reason());
        assertTrue(new BedrockPlayers(name -> Broken.class).detect(JAVA).reason().contains("API error"));
        assertEquals("Geyser", new BedrockPlayers(name -> Geyser.class).detect(BEDROCK).provider());
    }
}
