package project;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Collects statistics about the simulation:
 * - When emergencies were triggered
 * - When manual overrides happened
 * - How many times each type occurred
 */
public class Statistics {

    // Simple singleton so we can call Statistics.getInstance() from anywhere
    private static final Statistics INSTANCE = new Statistics();

    public static Statistics getInstance() {
        return INSTANCE;
    }

    // --- Internal data ---

    private int totalEmergencyCalls = 0;
    private int totalManualOverrides = 0;

    private final Map<String, Integer> emergencyTypeCounts = new HashMap<>();
    private final List<String> eventLog = new ArrayList<>();

    private final DateTimeFormatter timeFormat =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private Statistics() { }

    // --- Logging methods ---

    public synchronized void logEmergency(String type) {
        totalEmergencyCalls++;
        emergencyTypeCounts.merge(type.toUpperCase(), 1, Integer::sum);

        String ts = LocalDateTime.now().format(timeFormat);
        String msg = "[" + ts + "] EMERGENCY CALLED: " + type;
        eventLog.add(msg);
        System.out.println(msg);
    }

    public synchronized void logManualOverride(String description) {
        totalManualOverrides++;

        String ts = LocalDateTime.now().format(timeFormat);
        String msg = "[" + ts + "] MANUAL OVERRIDE: " + description;
        eventLog.add(msg);
        System.out.println(msg);
    }

    // --- Accessors for future use in report / UI ---

    public synchronized int getTotalEmergencyCalls() {
        return totalEmergencyCalls;
    }

    public synchronized int getTotalManualOverrides() {
        return totalManualOverrides;
    }

    public synchronized Map<String, Integer> getEmergencyTypeCounts() {
        return new HashMap<>(emergencyTypeCounts);
    }

    public synchronized List<String> getEventLogSnapshot() {
        return new ArrayList<>(eventLog);
    }

    @Override
    public synchronized String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== STATISTICS SUMMARY ===\n");
        sb.append("Total emergency calls  : ").append(totalEmergencyCalls).append('\n');
        sb.append("Total manual overrides : ").append(totalManualOverrides).append('\n');
        sb.append("By emergency type:\n");
        for (Map.Entry<String, Integer> e : emergencyTypeCounts.entrySet()) {
            sb.append("  ").append(e.getKey()).append(" : ").append(e.getValue()).append('\n');
        }
        return sb.toString();
    }
}
