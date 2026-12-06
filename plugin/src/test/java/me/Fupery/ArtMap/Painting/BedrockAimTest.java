package me.Fupery.ArtMap.Painting;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import me.Fupery.ArtMap.Easel.Easel;
import me.Fupery.ArtMap.mocks.PluginTestSupport;

class BedrockAimTest extends PluginTestSupport {
    @BeforeAll static void setup() throws Exception { bootstrap(); }
    @Test void liveFrameAndEyeBaselineWithMeasuredCorrections() {
        Player player=mock(Player.class); Easel easel=mock(Easel.class);
        when(player.getEyeLocation()).thenReturn(new Location(null, 10,64,18));
        when(easel.getCanvasLocation()).thenReturn(new Location(null,10,64,20));
        when(easel.getFacing()).thenReturn(BlockFace.NORTH);
        YamlConfiguration config=new YamlConfiguration();
        var hit=new BedrockAim(config,4).project(player,easel,0,0);
        assertTrue(hit.onCanvas()); assertEquals(16,hit.x()); assertEquals(16,hit.y());
        config.set("bedrockCursor.eye-up",.25);
        config.set("bedrockCursor.eye-right",.25);
        hit=new BedrockAim(config,4).project(player,easel,0,0);
        assertEquals(24,hit.x()); assertEquals(8,hit.y());
        config.set("bedrockCursor.eye-up",Double.NaN);
        assertFalse(new BedrockAim(config,4).project(player,easel,0,0).onCanvas());
        when(easel.getCanvasLocation()).thenReturn(null);
        assertFalse(new BedrockAim(new YamlConfiguration(),4).project(player,easel,0,0).onCanvas());
    }
}
