package com.seatwise.app;

import java.nio.file.Path;
import java.util.List;

/**
 * Entry point.
 * Browser UI (default): {@code java -jar target/seatwise.jar}
 * Browser explicit: {@code java -jar target/seatwise.jar --web}
 * Swing GUI: {@code java -jar target/seatwise.jar --ui}
 * Console menu: {@code java -jar target/seatwise.jar --console}
 * Scripted demo: {@code java -jar target/seatwise.jar --demo}
 * Optional: {@code --db path/to/file.db} {@code --port 8080}
 */
public final class Main {

    private static final Path DEFAULT_DB = Path.of("data", "seatwise.db");
    private static final Path DEFAULT_DEMO_DB = Path.of("data", "seatwise-demo.db");
    private static final int MAX_PORT = 65_535;

    private Main() {
    }

    public static void main(String[] args) {
        LaunchOptions options = LaunchOptions.parse(args);
        if (options.demo()) {
            DemoRunner.run(options.databaseFile());
        } else if (options.console()) {
            try (SeatWiseApp app = SeatWiseApp.open(AppConfig.interactive(options.databaseFile()))) {
                new ConsoleUI(app, System.in, System.out).run();
            }
        } else if (options.swingUi()) {
            SeatWiseGui.launch(options.databaseFile());
        } else {
            SeatWiseWebServer.launch(options.databaseFile(), options.port(), true);
        }
    }

    record LaunchOptions(boolean demo, boolean console, boolean swingUi, Path databaseFile, int port) {

        static LaunchOptions parse(String[] args) {
            List<String> list = List.of(args);
            boolean demo = list.contains("--demo");
            // When both are given, whichever comes last wins.
            boolean swingUi = list.lastIndexOf("--ui") > list.lastIndexOf("--web");
            String db = valueOf(list, "--db");
            Path database = db != null ? Path.of(db) : demo ? DEFAULT_DEMO_DB : DEFAULT_DB;
            return new LaunchOptions(demo, list.contains("--console"), swingUi, database,
                    parsePort(valueOf(list, "--port")));
        }

        private static String valueOf(List<String> args, String flag) {
            int at = args.lastIndexOf(flag);
            return at >= 0 && at + 1 < args.size() ? args.get(at + 1) : null;
        }

        private static int parsePort(String value) {
            if (value == null) {
                return SeatWiseWebServer.defaultPort();
            }
            try {
                int port = Integer.parseInt(value);
                return port >= 0 && port <= MAX_PORT ? port : SeatWiseWebServer.defaultPort();
            } catch (NumberFormatException e) {
                return SeatWiseWebServer.defaultPort();
            }
        }
    }
}
