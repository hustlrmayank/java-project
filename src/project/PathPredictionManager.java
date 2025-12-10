package project;
import java.util.List;
/**
* PathPredictionManager:
*  - Looks ahead along the emergency vehicle's route
*  - Turns upcoming lights on the route GREEN
*  - Blocks cross-lane lights (RED) at those intersections
*/

public class PathPredictionManager {

 private final List<TrafficLight> lights;

 // How far ahead (in pixels) to prepare the corridor
 private final double corridorDistanceAhead = 300;

 // Radius around an intersection to consider "same intersection"
 private final double crossBlockRadius = 80;

 public PathPredictionManager(List<TrafficLight> lights) {
     this.lights = lights;
 }

 /**
  * Call this every frame from TrafficPanel.update().
  * Emergency can be null (no emergency active).
  */
 public void updateForEmergency(Vehicle emergency) {
     // 1) Clear any previous path override every frame
     for (TrafficLight light : lights) {
         light.clearPathOverride();
     }

     if (emergency == null) {
         return; // nothing to do if no emergency vehicle
     }

     String dir = emergency.getDirection();

     // 2) For each light, if it is ahead on the same oriented road, turn it GREEN
     for (TrafficLight light : lights) {
         String orientation = light.getOrientation();

         if (isOnSameRouteAndAhead(emergency, light, dir, orientation)) {
             // This light is on the emergency corridor route
             light.setPathOverrideState(2); // force GREEN

             // 3) For this intersection, block cross lanes
             for (TrafficLight other : lights) {
                 if (other == light) continue;

                 String otherOrientation = other.getOrientation();
                 if (!otherOrientation.equals(orientation)
                         && isSameIntersection(light, other)) {
                     // Cross-lane light at same intersection -> force RED
                     other.setPathOverrideState(0);
                 }
             }
         }
     }
 }

 // Check if 'light' is ahead of 'emergency' along its direction of travel
 private boolean isOnSameRouteAndAhead(Vehicle emergency,
                                       TrafficLight light,
                                       String dir,
                                       String orientation) {
     double ex = emergency.getX();
     double ey = emergency.getY();
     int lx = light.getX();
     int ly = light.getY();

     // North-South route: only relevant for N/S moving vehicles
     if (orientation.equals("North-South")) {
         if (dir.equals("N")) {
             // moving downwards (y increasing) towards bigger y
             return (ly > ey) && ((ly - ey) <= corridorDistanceAhead)
                     && Math.abs(ex - lx) < 60;
         } else if (dir.equals("S")) {
             // moving upwards (y decreasing) towards smaller y
             return (ly < ey) && ((ey - ly) <= corridorDistanceAhead)
                     && Math.abs(ex - lx) < 60;
         }
     }

     // East-West route: only relevant for E/W moving vehicles
     if (orientation.equals("East-West")) {
         if (dir.equals("E")) {
             // moving right (x increasing) towards bigger x
             return (lx > ex) && ((lx - ex) <= corridorDistanceAhead)
                     && Math.abs(ey - ly) < 60;
         } else if (dir.equals("W")) {
             // moving left (x decreasing) towards smaller x
             return (lx < ex) && ((ex - lx) <= corridorDistanceAhead)
                     && Math.abs(ey - ly) < 60;
         }
     }

     return false;
 }

 // Check if two lights belong to roughly the same intersection
 private boolean isSameIntersection(TrafficLight a, TrafficLight b) {
     int ax = a.getX();
     int ay = a.getY();
     int bx = b.getX();
     int by = b.getY();

     return Math.abs(ax - bx) <= crossBlockRadius
             && Math.abs(ay - by) <= crossBlockRadius;
 }
}
