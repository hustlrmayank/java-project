
// FINAL VERSION 
package project;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.net.ServerSocket;
import java.net.Socket;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * TrafficControlApp
 *
 * - One main intersection with:
 *   - Horizontal (East–West) road
 *   - Vertical (North–South) road
 * - Traffic lights grouped by orientation:
 *   - North–South group
 *   - East–West group
 * - Normal mode: groups alternate green / red with yellow phases.
 * - Emergency mode: only the lane of the emergency vehicle is given green,
 *   all cross traffic is set to red.
 * - Remote emergency commands via TCP (port 5000).
 */
public class TrafficControlApp extends JFrame {

    private final TrafficPanel trafficPanel;
    private final Timer simulationTimer;
    private final EmergencySignalService emergencySignalService;

    public TrafficControlApp() {
        setTitle("Traffic Control System");
        setSize(1000, 700);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        trafficPanel = new TrafficPanel();
        ControlPanel controlPanel = new ControlPanel(trafficPanel);

        add(trafficPanel, BorderLayout.CENTER);
        add(controlPanel, BorderLayout.SOUTH);

        // Simulation timer: moves vehicles, updates lights, etc.
        simulationTimer = new Timer(50, e -> {
            trafficPanel.update();
            trafficPanel.repaint();
        });
        simulationTimer.start();

        // Start server for emergency messages
        emergencySignalService = new EmergencySignalService(trafficPanel, 5000);
        emergencySignalService.startListening();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            TrafficControlApp app = new TrafficControlApp();
            app.setVisible(true);
        });
    }
}

/**
 * Panel that draws roads, lights and vehicles,
 * and implements the traffic logic.
 */
class TrafficPanel extends JPanel {

    // ====== SIMULATION STATE ======
    private final ArrayList<TrafficLight> trafficLights = new ArrayList<>();
    private final ArrayList<Vehicle> vehicles = new ArrayList<>();
    private final Random random = new Random();

    private Vehicle activeEmergencyVehicle = null;
    private final PathPredictionManager pathPredictionManager;

    private boolean autoMode = true;
    private int vehicleSpawnCounter = 0;

    // ====== GROUP CYCLE (NS vs EW) ======
    private enum Phase { NS_GREEN, NS_YELLOW, EW_GREEN, EW_YELLOW }

    private Phase phase = Phase.NS_GREEN;
    private int phaseTimer = 0;

    // timings in "ticks" (each tick = 50 ms)
    private static final int GREEN_DURATION  = 120; // ~6 s
    private static final int YELLOW_DURATION = 40;  // ~2 s

    public TrafficPanel() {
        setBackground(new Color(34, 34, 34));

        /*
         * Geometry:
         *  - Intersection center around (500, 350).
         *  - Vertical road: x from 450 to 550.
         *  - Horizontal road: y from 300 to 400.
         *
         * Lights:
         *  - Two NS lights (one for north-approach, one for south-approach)
         *  - Two EW lights (one for west-approach, one for east-approach)
         *
         * Orientation values must stay "North-South" / "East-West"
         * so PathPredictionManager can group them.
         */

        // North–South lights (controls vertical movement)
        trafficLights.add(new TrafficLight(500, 260, "North-South")); // index 0: controls cars from north (going down)
        trafficLights.add(new TrafficLight(500, 440, "North-South")); // index 1: controls cars from south (going up)

        // East–West lights (controls horizontal movement)
        trafficLights.add(new TrafficLight(410, 350, "East-West"));   // index 2: controls cars from west (going right)
        trafficLights.add(new TrafficLight(590, 350, "East-West"));   // index 3: controls cars from east (going left)

        pathPredictionManager = new PathPredictionManager(trafficLights);
    }

    /**
     * Main simulation step (called from Timer).
     */
    public void update() {

        // ===== 1. Update all vehicles & remove off-screen =====
        for (int i = vehicles.size() - 1; i >= 0; i--) {
            Vehicle v = vehicles.get(i);
            v.update(trafficLights, vehicles, activeEmergencyVehicle);

            if (v.isOffScreen()) {
                vehicles.remove(i);
            }
        }

        // ===== 2. Detect any active emergency vehicle =====
        detectActiveEmergencyVehicle();

        // ===== 3. Update traffic lights =====
        updateTrafficLights();

        // ===== 4. Path prediction green corridor & blocking =====
        pathPredictionManager.updateForEmergency(activeEmergencyVehicle);

        // ===== 5. Spawn normal vehicles only when NO emergency =====
        if (activeEmergencyVehicle == null) {
            vehicleSpawnCounter++;
            if (vehicleSpawnCounter > 60) { // about once per 3 seconds
                spawnNormalVehicle();
                vehicleSpawnCounter = 0;
            }
        }
    }

    // ---------------- EMERGENCY & LIGHT GROUPING ----------------

    private void detectActiveEmergencyVehicle() {
        activeEmergencyVehicle = null;
        for (Vehicle v : vehicles) {
            if (v.isEmergency()) {
                activeEmergencyVehicle = v;
                break;
            }
        }
    }

    /**
     * Implements the 9-step logic:
     *  - If emergency active: override cycle; only that direction is green.
     *  - Else: normal NS<->EW group cycling with yellow phases.
     */
    private void updateTrafficLights() {
        if (activeEmergencyVehicle != null) {
            // Emergency override mode
            applyEmergencyLightPattern();
        } else {
            // Normal automatic cycle
            applyNormalCyclePattern();
        }
    }

    private void applyNormalCyclePattern() {
        phaseTimer++;

        switch (phase) {
            case NS_GREEN:
                if (phaseTimer > GREEN_DURATION) {
                    phase = Phase.NS_YELLOW;
                    phaseTimer = 0;
                }
                break;
            case NS_YELLOW:
                if (phaseTimer > YELLOW_DURATION) {
                    phase = Phase.EW_GREEN;
                    phaseTimer = 0;
                }
                break;
            case EW_GREEN:
                if (phaseTimer > GREEN_DURATION) {
                    phase = Phase.EW_YELLOW;
                    phaseTimer = 0;
                }
                break;
            case EW_YELLOW:
                if (phaseTimer > YELLOW_DURATION) {
                    phase = Phase.NS_GREEN;
                    phaseTimer = 0;
                }
                break;
        }

        // Set light states according to group and phase
        for (TrafficLight light : trafficLights) {
            if ("North-South".equals(light.getOrientation())) {
                if (phase == Phase.NS_GREEN) {
                    light.setStateGreen();
                } else if (phase == Phase.NS_YELLOW) {
                    light.setStateYellow();
                } else {
                    light.setStateRed();
                }
            } else { // East-West
                if (phase == Phase.EW_GREEN) {
                    light.setStateGreen();
                } else if (phase == Phase.EW_YELLOW) {
                    light.setStateYellow();
                } else {
                    light.setStateRed();
                }
            }
            light.setEmergencyOverride(false);
        }
    }

    /**
     * Emergency override:
     *  - Only the approach that matches the emergency direction is green.
     *  - All cross directions are red.
     */
    private void applyEmergencyLightPattern() {
        String dir = activeEmergencyVehicle.getDirection();

        for (TrafficLight light : trafficLights) {
            if ("North-South".equals(light.getOrientation())) {
                if (dir.equals("N") || dir.equals("S")) {
                    light.setStateGreen();
                    light.setEmergencyOverride(true);
                } else {
                    light.setStateRed();
                    light.setEmergencyOverride(false);
                }
            } else { // East-West
                if (dir.equals("E") || dir.equals("W")) {
                    light.setStateGreen();
                    light.setEmergencyOverride(true);
                } else {
                    light.setStateRed();
                    light.setEmergencyOverride(false);
                }
            }
        }
    }

    // ---------------- VEHICLE SPAWNING ----------------

    private void spawnNormalVehicle() {
        int approach = random.nextInt(4);
        Color[] colors = {Color.BLUE, Color.CYAN, Color.GREEN, Color.YELLOW, Color.ORANGE};
        Color color = colors[random.nextInt(colors.length)];

        switch (approach) {
            case 0: // from north going down (South)
                vehicles.add(new Vehicle(480, -60, 0, 3, color, "S", false));
                break;
            case 1: // from south going up (North)
                vehicles.add(new Vehicle(520, 760, 0, -3, color, "N", false));
                break;
            case 2: // from west going right (East)
                vehicles.add(new Vehicle(-60, 330, 3, 0, color, "E", false));
                break;
            case 3: // from east going left (West)
                vehicles.add(new Vehicle(1060, 370, -3, 0, color, "W", false));
                break;
        }
    }

    /** Called by GUI / remote client to spawn an emergency vehicle */
    public void spawnEmergencyVehicle(String type) {
    	// for stats
    	Statistics.getInstance().logEmergency(type);

        int approach = random.nextInt(4);
        String dir;
        int x, y;
        double vx = 0, vy = 0;

        switch (approach) {
            case 0: // from north
                x = 480; y = -60; vy = 4; dir = "S"; break;
            case 1: // from south
                x = 520; y = 760; vy = -4; dir = "N"; break;
            case 2: // from west
                x = -60; y = 330; vx = 4; dir = "E"; break;
            default: // from east
                x = 1060; y = 370; vx = -4; dir = "W"; break;
        }

        Vehicle emergency = new Vehicle(x, y, vx, vy, Color.WHITE, dir, true);
        emergency.setEmergencyType(type);
        vehicles.add(emergency);
        activeEmergencyVehicle = emergency;
    }

    // ---------------- GUI BUTTON ACTIONS ----------------

    public void toggleAutoMode() {
        autoMode = !autoMode; // kept in case you want to extend later
        // for stats
        Statistics.getInstance()
        .logManualOverride("Auto Mode toggled to " + (autoMode ? "AUTO" : "MANUAL"));

    }

    public void changeLight(int index) {
        if (index >= 0 && index < trafficLights.size()) {
            trafficLights.get(index).manualStep();
            // for stats
            Statistics.getInstance()
            .logManualOverride("Manual light change on light index " + index);

        }
    }

    public void clearVehicles() {
        vehicles.clear();
        activeEmergencyVehicle = null;
        phase = Phase.NS_GREEN;
        phaseTimer = 0;
    }

    // ---------------- DRAWING ----------------

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2d = (Graphics2D) g;
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                             RenderingHints.VALUE_ANTIALIAS_ON);

        drawRoads(g2d);

        for (Vehicle v : vehicles) {
            v.draw(g2d);
        }
        for (TrafficLight light : trafficLights) {
            light.draw(g2d);
        }

        g2d.setColor(Color.WHITE);
        g2d.drawString("Vehicles: " + vehicles.size(), 10, 20);
        g2d.drawString("Mode: " + (autoMode ? "AUTO" : "MANUAL"), 10, 40);

        if (activeEmergencyVehicle != null) {
            g2d.setColor(Color.RED);
            g2d.setFont(new Font("Arial", Font.BOLD, 16));
            g2d.drawString("EMERGENCY: " + activeEmergencyVehicle.getEmergencyType(), 10, 70);
        }
    }

    private void drawRoads(Graphics2D g2d) {
        // Horizontal road
        g2d.setColor(new Color(60, 60, 60));
        g2d.fillRect(0, 300, getWidth(), 100);

        // Vertical road
        g2d.fillRect(450, 0, 100, getHeight());

        // Lane markings (dashed)
        g2d.setColor(Color.YELLOW);
        g2d.setStroke(new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL,
                                      0, new float[]{10}, 0));
        g2d.drawLine(0, 350, getWidth(), 350);  // horizontal center
        g2d.drawLine(500, 0, 500, getHeight()); // vertical center
    }
}

/**
 * Single traffic light. Its state is mostly driven by TrafficPanel’s
 * group logic, but it still supports manual stepping and emergency highlight.
 */
class TrafficLight {

    private final int x;
    private final int y;
    private final String orientation;

    // 0 = Red, 1 = Yellow, 2 = Green
    private int state = 0;

    // for drawing orange border when in emergency/path override
    private boolean emergencyOverride = false;

    // used by PathPredictionManager (null = no override)
    private Integer pathOverrideState = null;

    public TrafficLight(int x, int y, String orientation) {
        this.x = x;
        this.y = y;
        this.orientation = orientation;
    }

    public String getOrientation() { return orientation; }
    public int    getX()           { return x; }
    public int    getY()           { return y; }

    // --------- State setters used by TrafficPanel ---------

    public void setStateRed()    { state = 0; }
    public void setStateYellow() { state = 1; }
    public void setStateGreen()  { state = 2; }

    public void setEmergencyOverride(boolean value) { emergencyOverride = value; }

    public boolean isRed() { return state == 0; }

    /** Manual stepping for testing from buttons */
    public void manualStep() {
        state = (state + 1) % 3;
    }

    // --------- Methods expected by PathPredictionManager ---------

    /**
     * Called by PathPredictionManager to force this light
     * to a specific state (0=Red, 2=Green) as part of the
     * emergency corridor.
     */
    public void setPathOverrideState(Integer overrideState) {
        this.pathOverrideState = overrideState;
        if (overrideState != null) {
            this.state = overrideState;
            this.emergencyOverride = true;
        }
    }

    /**
     * Called by PathPredictionManager when there is no
     * longer an emergency or this light is not on the corridor.
     */
    public void clearPathOverride() {
        this.pathOverrideState = null;
        this.emergencyOverride = false;
    }

    public void draw(Graphics2D g2d) {
        g2d.setColor(emergencyOverride ? new Color(255, 100, 0) : Color.BLACK);
        g2d.fillRect(x - 15, y - 40, 30, 80);

        // Red
        g2d.setColor(state == 0 ? Color.RED : new Color(80, 0, 0));
        g2d.fillOval(x - 10, y - 35, 20, 20);

        // Yellow
        g2d.setColor(state == 1 ? Color.YELLOW : new Color(80, 80, 0));
        g2d.fillOval(x - 10, y - 10, 20, 20);

        // Green
        g2d.setColor(state == 2 ? Color.GREEN : new Color(0, 80, 0));
        g2d.fillOval(x - 10, y + 15, 20, 20);
    }
}


/**
 * Vehicle class: normal + emergency vehicles.
 * Implements:
 *  - stop at red close to intersection
 *  - yield rules at intersection to avoid collisions
 *  - emergency vehicles get priority
 */
class Vehicle {

    // Intersection box – only one normal car inside at a time
    private static final Rectangle INTERSECTION =
            new Rectangle(450, 300, 100, 100);

    private double x;
    private double y;
    private final double baseVx;
    private final double baseVy;
    private final Color color;
    private final String direction; // N, S, E, W
    private final boolean emergency;
    private String emergencyType = "";
    private int sirenFlash = 0;

    public Vehicle(double x, double y, double vx, double vy,
                   Color color, String direction, boolean emergency) {
        this.x = x;
        this.y = y;
        this.baseVx = vx;
        this.baseVy = vy;
        this.color = color;
        this.direction = direction;
        this.emergency = emergency;
    }

    public void setEmergencyType(String type) { this.emergencyType = type; }
    public boolean isEmergency()              { return emergency; }
    public String getEmergencyType()          { return emergencyType; }
    public String getDirection()              { return direction; }
    public double getX()                      { return x; }
    public double getY()                      { return y; }

    public void update(List<TrafficLight> lights,
                       List<Vehicle> allVehicles,
                       Vehicle emergencyVehicle) {

        double vx = baseVx;
        double vy = baseVy;

        if (!emergency) {
            if (shouldStopForRedLight(lights) ||
                shouldYieldToOtherVehicles(allVehicles) ||
                (emergencyVehicle != null && shouldStayBackOfEmergency(emergencyVehicle))) {
                vx = 0;
                vy = 0;
            }
        }

        x += vx;
        y += vy;

        if (emergency) {
            sirenFlash++;
        }
    }

    // ---------- Logic: obey red lights ----------

    private boolean shouldStopForRedLight(List<TrafficLight> lights) {
        for (TrafficLight light : lights) {
            if (!light.isRed()) continue;

            int lx = light.getX();
            int ly = light.getY();

            if (direction.equals("S")) {
                // moving down, approaching light from top
                if (Math.abs(x - lx) < 20 && y < ly && (ly - y) < 50)
                    return true;
            } else if (direction.equals("N")) {
                // moving up, approaching from bottom
                if (Math.abs(x - lx) < 20 && y > ly && (y - ly) < 50)
                    return true;
            } else if (direction.equals("E")) {
                // moving right, approaching from left
                if (Math.abs(y - ly) < 20 && x < lx && (lx - x) < 50)
                    return true;
            } else if (direction.equals("W")) {
                // moving left, approaching from right
                if (Math.abs(y - ly) < 20 && x > lx && (x - lx) < 50)
                    return true;
            }
        }
        return false;
    }

    // ---------- Logic: intersection safety & priority ----------

    private boolean shouldYieldToOtherVehicles(List<Vehicle> all) {
        Rectangle thisNow  = getCurrentBounds();
        Rectangle thisNext = getNextBounds();

        for (Vehicle other : all) {
            if (other == this) continue;

            Rectangle otherNow  = other.getCurrentBounds();
            Rectangle otherNext = other.getNextBounds();

            // If other car already in intersection, don't enter
            if (!this.emergency && INTERSECTION.intersects(otherNow)
                    && INTERSECTION.intersects(thisNext)) {
                return true;
            }

            // If both would overlap next tick, use priority
            if (thisNext.intersects(otherNext)) {
                if (!hasPriorityOver(other)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Rectangle getCurrentBounds() {
        int w, h;
        if (direction.equals("N") || direction.equals("S")) {
            w = 20;
            h = emergency ? 40 : 35;
        } else {
            w = emergency ? 40 : 35;
            h = 20;
        }
        return new Rectangle((int) Math.round(x), (int) Math.round(y), w, h);
    }

    private Rectangle getNextBounds() {
        int w, h;
        if (direction.equals("N") || direction.equals("S")) {
            w = 20;
            h = emergency ? 40 : 35;
        } else {
            w = emergency ? 40 : 35;
            h = 20;
        }
        int nx = (int) Math.round(x + baseVx);
        int ny = (int) Math.round(y + baseVy);
        return new Rectangle(nx, ny, w, h);
    }

    private boolean hasPriorityOver(Vehicle other) {
        if (this.emergency && !other.emergency) return true;
        if (!this.emergency && other.emergency) return false;

        double thisScore = progressScore();
        double otherScore = other.progressScore();
        if (thisScore > otherScore) return true;
        if (thisScore < otherScore) return false;

        return System.identityHashCode(this) > System.identityHashCode(other);
    }

    private double progressScore() {
        if (direction.equals("S")) return y;
        if (direction.equals("N")) return -y;
        if (direction.equals("E")) return x;
        if (direction.equals("W")) return -x;
        return 0;
    }

    private boolean shouldStayBackOfEmergency(Vehicle e) {
        if (!direction.equals(e.getDirection())) return false;

        double safeDist = 120;
        if (direction.equals("S")) {
            return e.getY() < y && (y - e.getY()) < safeDist;
        } else if (direction.equals("N")) {
            return e.getY() > y && (e.getY() - y) < safeDist;
        } else if (direction.equals("E")) {
            return e.getX() > x && (e.getX() - x) < safeDist;
        } else if (direction.equals("W")) {
            return e.getX() < x && (x - e.getX()) < safeDist;
        }
        return false;
    }

    // ---------- Misc ----------

    public boolean isOffScreen() {
        return x < -150 || x > 1150 || y < -150 || y > 850;
    }

    public void draw(Graphics2D g2d) {
        if (emergency) {
            // Emergency vehicle shape
            g2d.setColor(Color.WHITE);
            if (direction.equals("N") || direction.equals("S")) {
                g2d.fillRect((int) x, (int) y, 20, 40);

                Color sirenColor = (sirenFlash / 8) % 2 == 0 ? Color.RED : Color.BLUE;
                g2d.setColor(sirenColor);
                g2d.fillOval((int) x + 2, (int) y + 5, 6, 6);
                g2d.fillOval((int) x + 12, (int) y + 5, 6, 6);

                g2d.setColor(Color.BLACK);
                g2d.setFont(new Font("Arial", Font.BOLD, 8));
                String label = emergencyType.isEmpty() ? "EMG" :
                        emergencyType.toUpperCase().substring(0, Math.min(3, emergencyType.length()));
                g2d.drawString(label, (int) x + 1, (int) y + 25);
            } else {
                g2d.fillRect((int) x, (int) y, 40, 20);

                Color sirenColor = (sirenFlash / 8) % 2 == 0 ? Color.RED : Color.BLUE;
                g2d.setColor(sirenColor);
                g2d.fillOval((int) x + 5, (int) y + 2, 6, 6);
                g2d.fillOval((int) x + 5, (int) y + 12, 6, 6);

                g2d.setColor(Color.BLACK);
                g2d.setFont(new Font("Arial", Font.BOLD, 8));
                String label = emergencyType.isEmpty() ? "EMG" :
                        emergencyType.toUpperCase().substring(0, Math.min(3, emergencyType.length()));
                g2d.drawString(label, (int) x + 15, (int) y + 13);
            }
        } else {
            // Normal car
            g2d.setColor(color);
            if (direction.equals("N") || direction.equals("S")) {
                g2d.fillRect((int) x, (int) y, 20, 35);
            } else {
                g2d.fillRect((int) x, (int) y, 35, 20);
            }
        }
    }
}

/**
 * Bottom control panel: mode toggle, manual light control, emergency spawn.
 */
class ControlPanel extends JPanel {

    public ControlPanel(TrafficPanel trafficPanel) {
        setBackground(new Color(50, 50, 50));
        setPreferredSize(new Dimension(1000, 90));
        setLayout(new FlowLayout(FlowLayout.CENTER, 15, 10));

        JButton autoToggle = new JButton("Toggle Auto/Manual (visual only)");
        style(autoToggle, new Color(70, 130, 180));
        autoToggle.addActionListener(e -> trafficPanel.toggleAutoMode());

        JButton l1 = new JButton("Light 1");
        JButton l2 = new JButton("Light 2");
        JButton l3 = new JButton("Light 3");
        JButton l4 = new JButton("Light 4");

        style(l1, new Color(70, 130, 180));
        style(l2, new Color(70, 130, 180));
        style(l3, new Color(70, 130, 180));
        style(l4, new Color(70, 130, 180));

        l1.addActionListener(e -> trafficPanel.changeLight(0));
        l2.addActionListener(e -> trafficPanel.changeLight(1));
        l3.addActionListener(e -> trafficPanel.changeLight(2));
        l4.addActionListener(e -> trafficPanel.changeLight(3));

        JButton ambulance = new JButton(" Ambulance");
        JButton police    = new JButton(" Police");
        JButton vip       = new JButton(" VIP");

        style(ambulance, new Color(220, 20, 60));
        style(police,    new Color(0, 100, 200));
        style(vip,       new Color(139, 0, 139));

        ambulance.addActionListener(e -> trafficPanel.spawnEmergencyVehicle("Ambulance"));
        police.addActionListener(e -> trafficPanel.spawnEmergencyVehicle("Police"));
        vip.addActionListener(e -> trafficPanel.spawnEmergencyVehicle("VIP"));

        JButton clear = new JButton("Clear All Vehicles");
        style(clear, new Color(180, 70, 70));
        clear.addActionListener(e -> trafficPanel.clearVehicles());
        
        // for stats button
        JButton stats = new JButton("Show Stats");
        style(stats, new Color(60, 160, 60));
        stats.addActionListener(e -> {
            Window owner = SwingUtilities.getWindowAncestor(this);
            StatsWindow dialog = new StatsWindow(owner);
            dialog.setVisible(true);
        });


        add(autoToggle);
        add(l1);
        add(l2);
        add(l3);
        add(l4);
        add(ambulance);
        add(police);
        add(vip);
        add(clear);
        add(stats);
    }

    private void style(JButton b, Color bg) {
        b.setBackground(bg);
        b.setForeground(Color.WHITE);
        b.setFont(new Font("Arial", Font.BOLD, 11));
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
    }
}

/**
 * Server which accepts emergency messages from remote clients
 * and triggers emergency vehicles in the simulation.
 */
// for stats window
class StatsWindow extends JDialog {

    private final JTextArea textArea;

    public StatsWindow(Window owner) {
        super(owner, "Simulation Statistics", ModalityType.MODELESS);
        setSize(450, 500);
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());

        textArea = new JTextArea();
        textArea.setEditable(false);
        textArea.setFont(new Font("Monospaced", Font.PLAIN, 12));

        JScrollPane scroll = new JScrollPane(textArea);
        add(scroll, BorderLayout.CENTER);

        JButton refresh = new JButton("Refresh");
        refresh.addActionListener(e -> refreshContent());

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        bottom.add(refresh);
        add(bottom, BorderLayout.SOUTH);

        // Load current stats when window opens
        refreshContent();
    }

    private void refreshContent() {
        Statistics stats = Statistics.getInstance();

        StringBuilder sb = new StringBuilder();
        sb.append(stats.toString()).append("\n");
        sb.append("=== EVENT LOG ===\n");

        for (String line : stats.getEventLogSnapshot()) {
            sb.append(line).append('\n');
        }

        textArea.setText(sb.toString());
        textArea.setCaretPosition(0); // scroll to top
    }
}

class EmergencySignalService {

    private final TrafficPanel trafficPanel;
    private final int port;

    public EmergencySignalService(TrafficPanel trafficPanel, int port) {
        this.trafficPanel = trafficPanel;
        this.port = port;
    }

    public void startListening() {
        Thread t = new Thread(this::listenLoop, "EmergencySignalService");
        t.setDaemon(true);
        t.start();
    }

    private void listenLoop() {
        try (ServerSocket serverSocket = new ServerSocket(port)) {
            System.out.println("EmergencySignalService listening on port " + port);

            while (true) {
                Socket clientSocket = serverSocket.accept();
                System.out.println("Client connected: " + clientSocket.getRemoteSocketAddress());
                handleClient(clientSocket);
            }

        } catch (IOException e) {
            System.err.println("Error in EmergencySignalService: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void handleClient(Socket clientSocket) {
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(clientSocket.getInputStream()))) {

            String line;
            while ((line = in.readLine()) != null) {
                String message = line.trim().toUpperCase();
                System.out.println("Received: " + message);

                if (message.contains("AMBULANCE")) {
                    SwingUtilities.invokeLater(
                            () -> trafficPanel.spawnEmergencyVehicle("Ambulance")
                    );
                } else if (message.contains("POLICE")) {
                    SwingUtilities.invokeLater(
                            () -> trafficPanel.spawnEmergencyVehicle("Police")
                    );
                } else if (message.contains("VIP")) {
                    SwingUtilities.invokeLater(
                            () -> trafficPanel.spawnEmergencyVehicle("VIP")
                    );
                }
            }

        } catch (IOException e) {
            System.err.println("Client connection error: " + e.getMessage());
        } finally {
            try {
                clientSocket.close();
            } catch (IOException ignored) {
            }
        }
    }
}

