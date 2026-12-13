package me.Fupery.ArtMap.Painting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import org.bukkit.Location;

final class CursorTrace {
    static final int MAX_ROWS = 1024;
    static final String HEADER = "sequence,elapsed_ns,platform,provider,mode,packet,event,rotation_packet,rotation_age_ns,yaw,pitch,"
            + "player_x,player_y,player_z,eye_x,eye_y,eye_z,vehicle_type,vehicle_x,vehicle_y,vehicle_z,"
            + "frame_x,frame_y,frame_z,facing,plane_x,plane_y,plane_z,origin_x,origin_y,origin_z,"
            + "correction_right,correction_up,correction_depth,canvas_width,canvas_height,"
            + "hit_x,hit_y,hit_z,u,v,logical_x,logical_y,target,write_count,first_write_x,first_write_y,aim_cell_written";

    private final long started = System.nanoTime();
    private final List<String> rows = new ArrayList<>();

    boolean full() { return rows.size() >= MAX_ROWS; }

    static final class Row {
        private final StringJoiner fields = new StringJoiner(",");

        Row add(Object... values) {
            for (Object value : values) fields.add(value == null ? "" : value.toString());
            return this;
        }

        Row location(Location location) {
            return location == null ? add(null, null, null) : add(location.getX(), location.getY(), location.getZ());
        }
    }

    Row row(long now) { return new Row().add(rows.size() + 1, now - started); }

    void append(Row row) {
        if (!full()) rows.add(row.fields.toString());
    }

    void export(Path folder) throws IOException {
        Files.createDirectories(folder);
        List<String> lines = new ArrayList<>(rows.size() + 1);
        lines.add(HEADER);
        lines.addAll(rows);
        Path temp = Files.createTempFile(folder, "cursor-trace-", ".tmp");
        try {
            Files.write(temp, lines, StandardCharsets.UTF_8);
            Files.move(temp, folder.resolve("bedrock-cursor-trace.csv"), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
