package com.seatwise.app;

import com.seatwise.web.WebServer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

/**
 * Entry point.
 * Interactive: {@code java -jar target/seatwise.jar}
 * Demo: {@code java -jar target/seatwise.jar --demo}
 * Web page: {@code java -jar target/seatwise.jar --web} then open http://localhost:8080
 * Optional: {@code --db path/to/file.db} and {@code --port 8080}
 */
public final class Main {

    private static final Path DEFAULT_DB = Path.of("data", "seatwise.db");
    private static final Path DEFAULT_DEMO_DB = Path.of("data", "seatwise-demo.db");
    private static final int DEFAULT_PORT = 8080;
    private static final int MAX_PORT = 65_535;

    private Main() {
    }

    public static void main(String[] args) {
        LaunchOptions options = LaunchOptions.parse(args);
        if (options.demo()) {
            DemoRunner.run(options.databaseFile());
        } else if (options.web()) {
            runWeb(options);
        } else {
            try (SeatWiseApp app = SeatWiseApp.open(AppConfig.interactive(options.databaseFile()))) {
                new ConsoleUI(app, System.in, System.out).run();
            }
        }
    }

    private static void runWeb(LaunchOptions options) {
        try (SeatWiseApp app = SeatWiseApp.open(AppConfig.interactive(options.databaseFile()));
                WebServer web = WebServer.start(app, options.port())) {
            System.out.println("SeatWise web UI: http://localhost:" + web.port() + "  (press Enter to stop)");
            if (System.in.read() < 0) {
                new CountDownLatch(1).await();
            }
        } catch (IOException e) {
            System.err.println("Could not start the web UI: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    record LaunchOptions(boolean demo, boolean web, int port, Path databaseFile) {

        static LaunchOptions parse(String[] args) {
            boolean demo = false;
            boolean web = false;
            int port = DEFAULT_PORT;
            Path database = null;
            for (int i = 0; i < args.length; i++) {
                if ("--demo".equals(args[i])) {
                    demo = true;
                } else if ("--web".equals(args[i])) {
                    web = true;
                } else if ("--port".equals(args[i]) && i + 1 < args.length) {
                    i++;
                    port = parsePort(args[i]);
                } else if ("--db".equals(args[i]) && i + 1 < args.length) {
                    i++;
                    database = Path.of(args[i]);
                }
            }
            if (database == null) {
                database = demo ? DEFAULT_DEMO_DB : DEFAULT_DB;
            }
            return new LaunchOptions(demo, web, port, database);
        }

        private static int parsePort(String value) {
            try {
                int port = Integer.parseInt(value);
                return port >= 0 && port <= MAX_PORT ? port : DEFAULT_PORT;
            } catch (NumberFormatException e) {
                return DEFAULT_PORT;
            }
        }
    }
}
