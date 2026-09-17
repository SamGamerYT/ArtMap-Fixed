package me.Fupery.ArtMap.api.Utils;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * Version handles the minor changes between different MC versions.
 * Such as dye and sign renames.
 */
public class Version implements Comparable<Version> {
    private static final Pattern LABELED_MINECRAFT_VERSION = Pattern.compile(
            "(?i)\\b(?:MC|Minecraft(?:\\s+version)?)\\s*[:=]\\s*(\\d+(?:\\.\\d+){1,3})\\b");
    private static final Pattern LEADING_NUMERIC_VERSION = Pattern.compile("^\\s*(\\d+(?:\\.\\d+)*).*");
    private final int[] numbers;

    public Version(Plugin plugin) {
        String[] strings = plugin.getDescription().getVersion().split("\\.");
        
        int[] numbers = new int[strings.length];
        for (int i = 0; i < strings.length; i++) {
            //chop anything like -SNAPSHOT off the version number.
            String str = strings[i];
            if(str.contains("-")) {
                str = str.substring(0, str.indexOf('-'));
            }
            //also wierdness like version: "7.0.0;02b731f"
            if(str.contains(";")) {
                str = str.substring(0, str.indexOf(';'));
            }
            //and this "7.0.4+f7ff984"
            if(str.contains("+")) {
                str = str.substring(0, str.indexOf('+'));
            }
            numbers[i] = Integer.parseInt(str);
        }
        this.numbers = numbers;
    }

    public Version(int... numbers) {
        this.numbers = numbers;
    }

    public static Version getBukkitVersion() {
        String minecraft = getMinecraftVersion();
        if (minecraft != null && !minecraft.trim().isEmpty()) {
            return getBukkitVersion(minecraft);
        }
        return getBukkitVersion(Bukkit.getServer().getBukkitVersion());
    }

    private static String getMinecraftVersion() {
        try {
            Object version = Bukkit.class.getMethod("getMinecraftVersion").invoke(null);
            return version instanceof String ? (String) version : null;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    /**
     * Debug method! Use the no argument method.
     * Parses a Minecraft/Bukkit version string into numeric components. This is
     * intentionally tolerant of server build metadata because Bukkit, Paper, and
     * Purpur do not all report implementation versions in the same format.
     *
     * @param bukkit The Bukkit or fallback implementation version string.
     * @return Version Version specific wrapper.
     */
    public static Version getBukkitVersion(String bukkit) {
        if (bukkit == null) {
            return new Version(0);
        }
        String baseVersion = findVersionCandidate(bukkit);
        if (baseVersion == null) return new Version(0);

        String[] parts = baseVersion.split("\\.");
        List<Integer> verNumbers = new ArrayList<>();
        for (String part : parts) {
            if (!part.matches("\\d+")) {
                break;
            }
            try {
                verNumbers.add(Integer.parseInt(part));
            } catch (NumberFormatException ignored) {
                break;
            }
        }
        if (verNumbers.isEmpty()) {
            return new Version(0);
        }

        int[] numbers = new int[verNumbers.size()];
        for (int i = 0; i < verNumbers.size(); i++) {
            numbers[i] = verNumbers.get(i);
        }
        return new Version(numbers);
    }

    private static String findVersionCandidate(String version) {
        Matcher labeledMinecraftVersion = LABELED_MINECRAFT_VERSION.matcher(version);
        if (labeledMinecraftVersion.find()) {
            return labeledMinecraftVersion.group(1);
        }

        String baseVersion = version.trim();
        int dashIndex = baseVersion.indexOf('-');
        if (dashIndex >= 0) {
            baseVersion = baseVersion.substring(0, dashIndex);
        }

        Matcher leadingNumericVersion = LEADING_NUMERIC_VERSION.matcher(baseVersion);
        return leadingNumericVersion.matches() ? leadingNumericVersion.group(1) : null;
    }

    @Override
    public int compareTo(Version ver) {
        int len = (ver.numbers.length < numbers.length) ? ver.numbers.length : numbers.length;
        for (int i = 0; i < len; i++) {
            int a = i < numbers.length ? numbers[i] : 0;
            int b = i < ver.numbers.length ? ver.numbers[i] : 0;
            if (a != b) {
                return (a > b) ? 1 : -1;
            }
        }
        return 0;
    }

    @Override
    public boolean equals(Object ver) {
        if(!(ver instanceof Version)) {
            return false;
        }
        Version cVer = (Version) ver;
        return cVer.isEqualTo(this.numbers);
        
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(this.numbers);
    }

    public boolean isGreaterThan(int... numbers) {
        return compareTo(new Version(numbers)) >= 1;
    }

    public boolean isGreaterOrEqualTo(int... numbers) {
        return compareTo(new Version(numbers)) >= 0;
    }

    public boolean isEqualTo(int... numbers) {
        return compareTo(new Version(numbers)) == 0;
    }

    public boolean isLessOrEqualTo(int... numbers) {
        return compareTo(new Version(numbers)) <= 0;
    }

    public boolean isLessThan(int... numbers) {
        return compareTo(new Version(numbers)) <= -1;
    }

    @Override
    public String toString() {
        if (numbers.length == 0) return "0";
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < numbers.length; i++) {
            sb.append(numbers[i]);
            if (i < numbers.length - 1) {
                sb.append('.');
            }
        }
        return sb.toString();
    }
}
