import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordingFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Turns a flight recording into one page: flame graphs, heat maps and how the cost went from commit
 * to commit. Usage: java scripts/Profile.java RECORDING HISTORY PAGE
 */
final class Profile {
    private static final String OURS = "dev.omega24.geode.";
    private static final String TESTS = OURS + "test.";

    /** Here Geode only passes on what the game draws. */
    private static final List<String> VANILLA =
            List.of(OURS + "hud.Hud.start", OURS + "hud.Hud$$Lambda");

    private static final int COLUMNS = 80;
    private static final int ROWS = 24;
    private static final int METHODS = 22;

    private static final class Node {
        final Map<String, Node> children = new TreeMap<>();
        long value;

        void add(List<String> path, long amount) {
            Node node = this;
            node.value += amount;
            for (String name : path) {
                node = node.children.computeIfAbsent(name, x -> new Node());
                node.value += amount;
            }
        }

        void write(StringBuilder out, String name, long least) {
            out.append("[\"")
                    .append(name.replace("\\", "").replace("\"", "'"))
                    .append("\",")
                    .append(value)
                    .append(",[");
            String comma = "";
            for (var child : children.entrySet()) {
                if (child.getValue().value < least) {
                    continue;
                }
                out.append(comma);
                child.getValue().write(out, child.getKey(), least);
                comma = ",";
            }
            out.append("]]");
        }
    }

    private record Frame(Instant at, long whole, long geode) {}

    private record Sample(Instant at, String method) {}

    private final Node time = new Node();
    private final Node memory = new Node();
    private final Node game = new Node();
    private final List<Frame> frames = new ArrayList<>();
    private final List<Sample> samples = new ArrayList<>();
    private final Map<String, Long> bySite = new HashMap<>();
    private final Map<String, Long> bytesBySite = new HashMap<>();

    static void main(String[] args) throws IOException {
        var profile = new Profile();
        try (var file = new RecordingFile(Path.of(args[0]))) {
            while (file.hasMoreEvents()) {
                profile.read(file.readEvent());
            }
        }
        profile.print();
        var history = Path.of(args[1]);
        var lines = Files.exists(history) ? Files.readAllLines(history) : List.<String>of();
        String page;
        try (var template = Files.newInputStream(Path.of(args[3]))) {
            page = new String(template.readAllBytes());
        }
        Files.writeString(Path.of(args[2]), page.replace("/*DATA*/null", profile.json(lines)));
        System.out.println("\nThe whole picture: " + Path.of(args[2]).toAbsolutePath());
    }

    private void read(RecordedEvent event) {
        switch (event.getEventType().getName()) {
            case "geode.Frame" ->
                    frames.add(
                            new Frame(
                                    event.getStartTime(),
                                    event.getLong("whole"),
                                    event.getLong("geode")));
            case "jdk.CPUTimeSample", "jdk.ExecutionSample" -> sample(event, 1, time, bySite, true);
            case "jdk.ObjectAllocationSample" ->
                    sample(event, event.getLong("weight"), memory, bytesBySite, false);
            default -> {}
        }
    }

    private void sample(
            RecordedEvent event, long amount, Node root, Map<String, Long> sites, boolean isTime) {
        if (event.getStackTrace() == null) {
            return;
        }
        var thread =
                event.getThread(
                        isTime && event.hasField("sampledThread")
                                ? "sampledThread"
                                : "eventThread");
        // The game names its thread later than the recorder looks.
        if (thread == null || !"main".equals(thread.getJavaName())) {
            return;
        }
        var path = new ArrayList<String>();
        for (RecordedFrame frame : event.getStackTrace().getFrames()) {
            if (frame.isJavaFrame()) {
                path.add(frame.getMethod().getType().getName() + "." + frame.getMethod().getName());
            }
        }
        // A sample starts at the innermost call.
        String own = path.stream().filter(Profile::isOurs).findFirst().orElse(null);
        Collections.reverse(path);
        if (isTime) {
            game.add(path.stream().map(Profile::shorten).toList(), amount);
        }
        if (own == null) {
            return;
        }
        int from = 0;
        while (!isOurs(path.get(from))) {
            from++;
        }
        root.add(path.subList(from, path.size()).stream().map(Profile::shorten).toList(), amount);
        sites.merge(shorten(own), amount, Long::sum);
        if (isTime) {
            samples.add(new Sample(event.getStartTime(), shorten(own)));
        }
    }

    private static boolean isOurs(String method) {
        return method.startsWith(OURS)
                && !method.startsWith(TESTS)
                && VANILLA.stream().noneMatch(method::startsWith);
    }

    /**
     * Keeps enough to see who it is: `module.grid.Grid.draw`, `mc.GuiRenderState.addText`,
     * `java.HashMap.get`.
     */
    private static String shorten(String method) {
        method = method.replaceAll("\\$\\$Lambda\\.0x\\w+", "");
        if (method.startsWith(OURS)) {
            return method.substring(OURS.length());
        }
        String[] parts = method.split("\\.");
        String name = parts[parts.length - 2] + "." + parts[parts.length - 1];
        boolean isGame = method.startsWith("net.minecraft.") || method.startsWith("com.mojang.");
        return (isGame ? "mc." : "java.") + name;
    }

    private void print() {
        if (!frames.isEmpty()) {
            long[] own =
                    frames.stream().mapToLong(Frame::geode).filter(x -> x > 0).sorted().toArray();
            System.out.printf(
                    "%d frames, Geode %.3f ms in the middle, %.3f in 1 of 100, %.2f at most%n",
                    frames.size(), at(own, 0.5), at(own, 0.99), at(own, 1));
        }
        System.out.printf(
                "Geode is %.1f %% of the time of the game%n",
                100.0 * time.value / Math.max(1, game.value));
        top("Time", bySite);
        top("New memory", bytesBySite);
    }

    private static double at(long[] sorted, double share) {
        return sorted.length == 0 ? 0 : sorted[(int) ((sorted.length - 1) * share)] / 1e6;
    }

    private static void top(String title, Map<String, Long> sites) {
        double all = sites.values().stream().mapToLong(x -> x).sum();
        System.out.println("\n" + title + " by method of Geode");
        ranked(sites)
                .limit(15)
                .forEach(e ->
                        System.out.printf(
                                "  %5.1f %%  %s%n", 100 * e.getValue() / all, e.getKey()));
    }

    private static java.util.stream.Stream<Map.Entry<String, Long>> ranked(
            Map<String, Long> sites) {
        return sites.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed());
    }

    private String json(List<String> history) {
        var out = new StringBuilder("{\"time\":");
        time.write(out, "Geode", Math.max(1, time.value / 1000));
        out.append(",\"memory\":");
        memory.write(out, "Geode", Math.max(1, memory.value / 1000));
        out.append(",\"game\":");
        game.write(out, "Render thread", Math.max(1, game.value / 1000));
        out.append(",\"frames\":")
                .append(frameHeat(false))
                .append(",\"own\":")
                .append(frameHeat(true));
        out.append(",\"methods\":").append(methodHeat());
        out.append(",\"history\":[");
        String comma = "";
        for (String line : history.stream().skip(1).filter(l -> !l.isBlank()).toList()) {
            out.append(comma).append('[');
            var cells =
                    Arrays.stream(line.split(","))
                            .map(c -> '"' + c.replace("\"", "'") + '"')
                            .toList();
            out.append(String.join(",", cells)).append(']');
            comma = ",";
        }
        return out.append("]}").toString().replace("</", "<\\/");
    }

    /** Frames in columns of time and rows of an eighth of a power of two. */
    private String frameHeat(boolean isOwn) {
        if (frames.isEmpty()) {
            return "null";
        }
        double start = seconds(frames.getFirst().at());
        double length = Math.max(1e-3, seconds(frames.getLast().at()) - start);
        double[] all =
                frames.stream()
                        .mapToDouble(f -> isOwn ? f.geode() : f.whole())
                        .filter(x -> x > 0)
                        .sorted()
                        .toArray();
        if (all.length == 0) {
            return "null";
        }
        double low = Math.log(all[(int) (all.length * 0.002)]);
        double high = Math.log(all[all.length - 1]);
        var counts = new int[ROWS][COLUMNS];
        for (Frame frame : frames) {
            long nanos = isOwn ? frame.geode() : frame.whole();
            if (nanos <= 0) {
                continue;
            }
            int row = (int) ((Math.log(nanos) - low) / Math.max(1e-9, high - low) * (ROWS - 1));
            int column = (int) ((seconds(frame.at()) - start) / length * (COLUMNS - 1));
            counts[Math.clamp(row, 0, ROWS - 1)][column]++;
        }
        return "{\"seconds\":%.2f,\"low\":%.6f,\"high\":%.6f,\"cells\":%s}"
                .formatted(
                        length,
                        Math.exp(low) / 1e6,
                        Math.exp(high) / 1e6,
                        Arrays.deepToString(counts));
    }

    private String methodHeat() {
        if (samples.isEmpty()) {
            return "null";
        }
        double start = samples.stream().mapToDouble(s -> seconds(s.at())).min().orElse(0);
        double length =
                Math.max(
                        1e-3,
                        samples.stream().mapToDouble(s -> seconds(s.at())).max().orElse(0) - start);
        var names = ranked(bySite).limit(METHODS).map(Map.Entry::getKey).toList();
        var counts = new int[names.size()][COLUMNS];
        for (Sample sample : samples) {
            int row = names.indexOf(sample.method());
            if (row >= 0) {
                counts[row][(int) ((seconds(sample.at()) - start) / length * (COLUMNS - 1))]++;
            }
        }
        var quoted = names.stream().map(n -> '"' + n + '"').toList();
        return "{\"seconds\":%.2f,\"names\":%s,\"cells\":%s}"
                .formatted(length, quoted, Arrays.deepToString(counts));
    }

    private static double seconds(Instant at) {
        return at.getEpochSecond() + at.getNano() / 1e9;
    }
}
