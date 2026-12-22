package me.Fupery.ArtMap.Command;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import org.bukkit.command.PluginCommand;
import org.bukkit.help.GenericCommandHelpTopic;
import org.bukkit.help.HelpMap;
import org.bukkit.help.HelpTopic;
import org.bukkit.help.IndexHelpTopic;
import org.bukkit.plugin.Plugin;

/** CraftBukkit retains command help beyond the lifetime of the command map entry. */
public final class CommandHelp {
    private CommandHelp() {}

    public static void register(HelpMap help, PluginCommand command) {
        help.addTopic(new GenericCommandHelpTopic(command));
    }

    public static void remove(Plugin owner) {
        HelpMap help = owner.getServer().getHelpMap();
        Collection<HelpTopic> topics = help.getHelpTopics();
        Set<HelpTopic> owned = new HashSet<>();
        try {
            Field command = GenericCommandHelpTopic.class.getDeclaredField("command");
            command.setAccessible(true);
            for (HelpTopic topic : topics) {
                if (topic instanceof GenericCommandHelpTopic
                        && command.get(topic) instanceof PluginCommand pluginCommand
                        && pluginCommand.getPlugin() == owner) {
                    owned.add(topic);
                }
            }
            if (owned.isEmpty()) return;
            Field children = IndexHelpTopic.class.getDeclaredField("allTopics");
            children.setAccessible(true);
            for (HelpTopic topic : java.util.List.copyOf(topics)) {
                if (topic instanceof IndexHelpTopic && children.get(topic) instanceof Collection<?> entries) {
                    for (HelpTopic entry : owned) {
                        if (entries.contains(entry)) entries.remove(entry);
                    }
                }
            }
            topics.removeAll(owned);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not release CraftBukkit command help for ArtMap", e);
        }
    }
}
