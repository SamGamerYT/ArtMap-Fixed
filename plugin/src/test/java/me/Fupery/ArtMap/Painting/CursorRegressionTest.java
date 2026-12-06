package me.Fupery.ArtMap.Painting;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import me.Fupery.ArtMap.IO.PixelTableManager;

class CursorRegressionTest {
    private static PixelTableManager tables(int resolution) {
        return PixelTableManager.buildTables(null,resolution);
    }

    @Test
    void initialUnknownAndNonFiniteAimCannotPaint() {
        Cursor cursor = new Cursor(0,tables(4));
        assertTrue(cursor.isOffCanvas());
        cursor.setRotation(0,0); assertFalse(cursor.isOffCanvas());
        cursor.setRotation(Float.NaN,0); assertTrue(cursor.isOffCanvas());
        cursor.setRotation(0,Float.POSITIVE_INFINITY); assertTrue(cursor.isOffCanvas());
        cursor.setRotation(180,0); assertTrue(cursor.isOffCanvas());
        cursor.setRotation(0,89); assertTrue(cursor.isOffCanvas());
        cursor.setRotation(0,0); assertFalse(cursor.isOffCanvas());
    }

    @ParameterizedTest
    @ValueSource(ints={1,2,4})
    void javaLookupCellsRemainUnchangedAtAllResolutions(int resolution) {
        PixelTableManager table = tables(resolution);
        float[] yaw = table.getYawBounds(); Object[] pitch = table.getPitchBounds();
        // The bundled, separately generated table is the compatibility oracle for Java.
        for (int offset : new int[]{0,90,-90,180}) {
            Cursor cursor = new Cursor(offset,table);
            for(int x=0;x<yaw.length-1;x++) {
                float[] row = (float[])pitch[x];
                for(int y=0;y<row.length-1;y++) {
                    cursor.setRotation((yaw[x]+yaw[x+1])/2+offset,(row[y]+row[y+1])/2);
                    String context="resolution="+resolution+" offset="+offset+" x="+x+" y="+y;
                    float samplePitch=(row[y]+row[y+1])/2;
                    // The shipped factor-1/2 tables have an inconsistent final boundary in column 0:
                    // interior values can exceed the table's declared lower edge. Fail closed there.
                    if (samplePitch < row[0] || samplePitch > row[row.length-1]) {
                        assertTrue(cursor.isOffCanvas(), "invalid bundled interval must not paint: "+context);
                        continue;
                    }
                    assertFalse(cursor.isOffCanvas(),context); assertEquals(x,cursor.getX(),context); assertEquals(y,cursor.getY(),context);
                }
            }
        }
    }

    @Test
    void yawOnlyChangesRecomputePitchDependentRowAndWrap() {
        PixelTableManager table=tables(4);
        Cursor cursor=new Cursor(0,table);
        Cursor fresh=new Cursor(0,table);
        cursor.setRotation(-30,20);
        int previous=cursor.getY();
        cursor.setYaw(0);
        fresh.setRotation(0,20);
        assertEquals(fresh.getY(),cursor.getY());
        assertNotEquals(previous,cursor.getY(), "changing horizontal distance changes the pitch row");
        cursor.setRotation(360,20); assertEquals(fresh.getX(),cursor.getX()); assertEquals(fresh.getY(),cursor.getY());
        Cursor south=new Cursor(180,table);
        south.setRotation(-180,0); assertFalse(south.isOffCanvas());
        int x=south.getX(); south.setYaw(180); assertEquals(x,south.getX());
    }
}
