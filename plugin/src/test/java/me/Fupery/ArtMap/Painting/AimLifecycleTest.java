package me.Fupery.ArtMap.Painting;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import me.Fupery.ArtMap.ArtMap;
import me.Fupery.ArtMap.Easel.Easel;
import me.Fupery.ArtMap.IO.Database.Map;
import me.Fupery.ArtMap.IO.Protocol.In.Packet.ArtistPacket;
import me.Fupery.ArtMap.IO.Protocol.In.Packet.PacketType;
import me.Fupery.ArtMap.mocks.PluginTestSupport;

class AimLifecycleTest extends PluginTestSupport {
    @BeforeAll static void setup() throws Exception { bootstrap(); }
    @Test void initialOrientationRotationThenImmediateStrokeAndTeardown() throws Exception {
        Player player=statefulPlayer("AimTest");
        when(player.getLocation()).thenReturn(new Location(null,0,64,0,20,-10));
        Easel easel=mock(Easel.class); when(easel.seatUser(player)).thenReturn(true);
        Map map=new Map(19001); ArtistHandler handler=new ArtistHandler();
        handler.addPlayer(player,easel,map,0);
        ArtSession session=handler.getCurrentSession(player);
        java.lang.reflect.Field f=ArtSession.class.getDeclaredField("canvas"); f.setAccessible(true);
        CanvasRenderer renderer=(CanvasRenderer)f.get(session);
        Cursor expected=new Cursor(0,ArtMap.instance().getPixelTable()); expected.setRotation(20,-10);
        assertArrayEquals(new byte[]{(byte)expected.getX(),(byte)expected.getY()},renderer.getCurrentPixel());
        player.getInventory().setItemInMainHand(item(Material.RED_DYE));
        Thread.sleep(200); // only the existing brush cooldown; no wait between LOOK and the click
        assertTrue(handler.handlePacket(player,new ArtistPacket.PacketLook(-12,14,"POSITION_LOOK")));
        expected.setRotation(-12,14);
        handler.handlePacket(player,new ArtistPacket.PacketInteract(ArtistPacket.PacketInteract.InteractType.ATTACK));
        assertEquals(ArtMap.instance().getDyePalette().getDye(item(Material.RED_DYE)).getColour(),renderer.getPixel(expected.getX(),expected.getY()));
        handler.removePlayer(player);
        assertFalse(session.isActive());
        assertTrue(handler.handlePacket(player,new ArtistPacket.PacketLook(30,20)));
        session.updatePosition(30,20); // an already-dispatched late callback also cannot touch a stopped renderer
        handler.stop();
        assertTrue(handler.handlePacket(player,new ArtistPacket.PacketArmSwing()));
        assertFalse(handler.containsPlayer(player));
    }

    @Test void translatedAttackSwingIsOneGestureInEitherOrder() {
        Player player=statefulPlayer("DuplicateTest");
        ArtSession session=new ArtSession(player,mock(Easel.class),new Map(19002),0);
        assertTrue(session.acceptLeftClick(PacketType.INTERACT));
        assertFalse(session.acceptLeftClick(PacketType.ARM_ANIMATION));
        assertTrue(session.acceptLeftClick(PacketType.ARM_ANIMATION));
        assertFalse(session.acceptLeftClick(PacketType.INTERACT));
        assertTrue(session.acceptLeftClick(PacketType.ARM_ANIMATION));
        assertTrue(session.acceptLeftClick(PacketType.ARM_ANIMATION),"successive ordinary swings still use brush cooldowns");
        assertTrue(session.beginSaveDialog()); assertFalse(session.beginSaveDialog());
        session.closeSaveDialog(); assertTrue(session.beginSaveDialog());
    }

    @Test void experimentalProjectionAppliesOnlyToDetectedBedrockPlayers() throws Exception {
        Player player=statefulPlayer("PlatformAim");
        when(player.getEyeLocation()).thenReturn(new Location(null,10,64,18));
        when(player.getLocation()).thenReturn(new Location(null,10,62.38,18,0,0));
        Easel easel=mock(Easel.class);
        when(easel.getCanvasLocation()).thenReturn(new Location(null,10,64,20));
        when(easel.getFacing()).thenReturn(org.bukkit.block.BlockFace.NORTH);
        var detector=mock(me.Fupery.ArtMap.Compatibility.BedrockPlayers.class);
        when(ArtMap.instance().getBedrockPlayers()).thenReturn(detector);
        var config=ArtMap.instance().getConfig();
        config.set("bedrockCursor.ray-projection",true);
        config.set("bedrockCursor.eye-up",.25);
        try {
            when(detector.isBedrock(player.getUniqueId())).thenReturn(true);
            ArtSession bedrock=new ArtSession(player,easel,new Map(19003),0);
            java.lang.reflect.Field field=ArtSession.class.getDeclaredField("canvas"); field.setAccessible(true);
            assertArrayEquals(new byte[]{16,8},((CanvasRenderer)field.get(bedrock)).getCurrentPixel());
            when(detector.isBedrock(player.getUniqueId())).thenReturn(false);
            ArtSession java=new ArtSession(player,easel,new Map(19004),0);
            Cursor expected=new Cursor(0,ArtMap.instance().getPixelTable()); expected.setRotation(0,0);
            assertArrayEquals(new byte[]{(byte)expected.getX(),(byte)expected.getY()},((CanvasRenderer)field.get(java)).getCurrentPixel());
        } finally {
            config.set("bedrockCursor.ray-projection",false); config.set("bedrockCursor.eye-up",0);
            when(ArtMap.instance().getBedrockPlayers()).thenReturn(null);
        }
    }
}
