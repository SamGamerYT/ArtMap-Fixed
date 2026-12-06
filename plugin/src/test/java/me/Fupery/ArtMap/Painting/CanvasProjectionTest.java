package me.Fupery.ArtMap.Painting;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CanvasProjectionTest {
    // Four world-space faces, with independently specified viewer-right axes and centre yaw.
    private static final int[][] FACES = {{0,-1,-1,0,0}, {0,1,1,0,180}, {1,0,0,-1,90}, {-1,0,0,1,-90}};

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 4})
    void centresCornersEdgesAndInteriorForEveryFace(int resolution) {
        double[][] targets = {{0,0}, {1,0}, {0,1}, {1,1}, {.5,.5}, {.25,.75}, {.75,.25}, {0,.5}, {1,.5}, {.5,0}, {.5,1}};
        int cells = 128 / resolution;
        for (int[] f : FACES) {
            CanvasProjection plane = new CanvasProjection(10, 64, 20, f[0], f[1], 1, 1, resolution);
            for (double[] target : targets) {
                double ex = 10 + f[0] * 2, ez = 20 + f[1] * 2;
                double tx = 10 + (target[0] - .5) * f[2], tz = 20 + (target[0] - .5) * f[3];
                double ty = 64 + .5 - target[1];
                CanvasProjection.Hit hit = plane.intersect(ex,64,ez, tx-ex,ty-64,tz-ez);
                assertTrue(hit.onCanvas());
                assertEquals(Math.min(cells-1, (int)(target[0]*cells)), hit.x());
                assertEquals(Math.min(cells-1, (int)(target[1]*cells)), hit.y());
                assertEquals(tx,hit.worldX(),1e-10);
                assertEquals(ty,hit.worldY(),1e-10);
                assertEquals(tz,hit.worldZ(),1e-10);
            }
            CanvasProjection.Hit centre = plane.aim(10+f[0]*2,64,20+f[1]*2,f[4],0);
            assertTrue(centre.onCanvas());
            assertEquals(.5,centre.u(),1e-10);
            assertEquals(.5,centre.v(),1e-10);
            assertEquals(centre.u(),plane.aim(10+f[0]*2,64,20+f[1]*2,f[4]+720,0).u(),1e-10);
        }
    }

    @ParameterizedTest
    @CsvSource({"-.01,.5", "1.01,.5", ".5,-.01", ".5,1.01", "-1,2"})
    void missesNeverClampToEdge(double u, double v) {
        CanvasProjection plane = new CanvasProjection(0,0,0,0,-1,1,1,4);
        CanvasProjection.Hit hit = plane.intersect(0,0,-2, .5-u,.5-v,2);
        assertFalse(hit.onCanvas()); assertEquals(-1,hit.x()); assertEquals(-1,hit.y());
    }

    @Test
    void parallelAwayBehindZeroAndNonFiniteRaysMiss() {
        CanvasProjection plane = new CanvasProjection(0,0,0,0,-1,1,1,4);
        assertFalse(plane.intersect(0,0,-2,1,0,0).onCanvas());
        assertFalse(plane.intersect(0,0,-2,0,0,-1).onCanvas());
        assertFalse(plane.intersect(0,0,2,0,0,-1).onCanvas());
        assertFalse(plane.intersect(0,0,-2,0,0,0).onCanvas());
        assertFalse(plane.intersect(Double.NaN,0,-2,0,0,1).onCanvas());
        assertFalse(plane.intersect(0,0,-2,0,Double.POSITIVE_INFINITY,1).onCanvas());
        assertFalse(plane.aim(0,0,-2,Float.NaN,0).onCanvas());
        assertFalse(plane.aim(0,0,-2,0,91).onCanvas());
        assertThrows(IllegalArgumentException.class,()->new CanvasProjection(0,0,0,0,-1,1,1,3));
        assertThrows(IllegalArgumentException.class,()->new CanvasProjection(0,0,0,1,1,1,1,4));
        assertThrows(IllegalArgumentException.class,()->new CanvasProjection(0,0,0,0,-1,0,1,4));
    }

    @Test
    void differentPhysicalCanvasDimensionsAndVerticalDirection() {
        CanvasProjection plane = new CanvasProjection(0,0,0,0,-1,2,4,4);
        CanvasProjection.Hit hit = plane.intersect(0,0,-2,-.5,1,2);
        assertTrue(hit.onCanvas()); assertEquals(24,hit.x()); assertEquals(8,hit.y());
        assertTrue(plane.aim(0,0,-2,0,10).v() > .5, "positive pitch looks down");
        assertTrue(plane.aim(0,0,-2,10,0).u() > .5, "positive yaw moves right on a north facing canvas");
    }
}
