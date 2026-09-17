package me.Fupery.ArtMap;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;

import org.bukkit.Server;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.InvalidDescriptionException;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.java.JavaPluginLoader;
import org.junit.Assert;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import be.seeseemelk.mockbukkit.MockBukkit;
import me.Fupery.ArtMap.mocks.MockUtil;

public class ArtMapTest {

    private MockUtil mocks;

    @Before
    public void setup() throws Exception {
        this.mocks = new MockUtil();
        MockBukkit.mock();
        MockBukkit.load(ArtMap.class);
    }

    @After
    public void teardown() {
        MockBukkit.unmock();
    }

    @Test
    public void testArtMapPlugin() throws FileNotFoundException, InvalidDescriptionException {
        //Bukkit Server Mock
        Server mockServer = MockBukkit.getMock();

        @SuppressWarnings( "deprecation" )
        JavaPluginLoader loader = new JavaPluginLoader(mockServer);

        File pluginYml = new File(getClass().getResource("/plugin.yml").getPath());
        PluginDescriptionFile desc = new PluginDescriptionFile(new FileInputStream(pluginYml));
        File datafolder = new File("./target/plugins/Artmap/");
        //File logFile = new File("./target/logs/artmap.log");
        datafolder.mkdirs();

        //Test Artmap enable
        ArtMap artmap = new ArtMap(loader,desc,datafolder,null);
        //spy the getCommand to come back with a mock
        artmap = Mockito.spy(artmap);
        Mockito.doReturn(mock(PluginCommand.class)).when(artmap).getCommand(any(String.class));

        Assert.assertNotNull("Artmap instnace null!",artmap);
        artmap.onEnable();
        Assert.assertNotNull("Artmap failed to enable.",ArtMap.instance());
    }

    @Test
    public void testDisableBeforeManagersInitializeDoesNotThrow() throws FileNotFoundException, InvalidDescriptionException {
        Server mockServer = MockBukkit.getMock();

        @SuppressWarnings( "deprecation" )
        JavaPluginLoader loader = new JavaPluginLoader(mockServer);

        File pluginYml = new File(getClass().getResource("/plugin.yml").getPath());
        PluginDescriptionFile desc = new PluginDescriptionFile(new FileInputStream(pluginYml));
        File datafolder = new File("./target/plugins/Artmap-partial/");
        datafolder.mkdirs();

        ArtMap artmap = new ArtMap(loader, desc, datafolder, null);
        artmap.onDisable();
        Assert.assertNull("Artmap instance should be cleared.", ArtMap.instance());
    }

    //Test artwork recycle does not delete map that is a completed artwork
}
