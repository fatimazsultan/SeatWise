package com.seatwise.app;

import com.seatwise.booking.Booking;
import com.seatwise.booking.Customer;
import com.seatwise.catalog.Event;
import com.seatwise.catalog.Seat;
import com.seatwise.catalog.SeatStatus;
import com.seatwise.common.Money;
import com.seatwise.common.PaymentFailedException;
import com.seatwise.common.SeatUnavailableException;
import com.seatwise.common.SeatWiseException;
import com.seatwise.notification.Notification;
import com.seatwise.payment.PaymentMethod;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;

/**
 * Graphical front-end for the live instructor demo. Uses the same SeatWiseApp
 * services as the console — checkout facade, inventory locks, payments, notifications.
 */
public final class SeatWiseGui extends JFrame {

    private static final long serialVersionUID = 1L;

    private static final Color AVAILABLE = new Color(0x2E, 0x7D, 0x32);
    private static final Color HELD = new Color(0xEF, 0x6C, 0x00);
    private static final Color BOOKED = new Color(0xC6, 0x28, 0x28);
    private static final Color SELECTED = new Color(0x15, 0x65, 0xC0);
    private static final Color BG = new Color(0xF4, 0xF6, 0xF8);
    private static final Color PANEL = Color.WHITE;
    private static final Color INK = new Color(0x1A, 0x23, 0x32);
    private static final int RACE_THREADS = 8;

    private final transient SeatWiseApp app;
    private final DefaultListModel<Event> eventModel = new DefaultListModel<>();
    private final JList<Event> eventList = new JList<>(eventModel);
    private final JPanel seatMapPanel = new JPanel();
    private final JLabel seatSummary = new JLabel("Select an event to load its seat map.");
    private final JTextField nameField = new JTextField("Aisha Khan");
    private final JTextField emailField = new JTextField("aisha@example.com");
    private final JTextField phoneField = new JTextField("+923001112233");
    private final JTextField bookingIdField = new JTextField();
    private final JComboBox<PaymentMethod> methodBox = new JComboBox<>(PaymentMethod.values());
    private final JTextField cardField = new JTextField("4242424242424242");
    private final JTextArea logArea = new JTextArea();
    private final JTextArea notifyArea = new JTextArea();
    private final Set<String> selectedSeatIds = new LinkedHashSet<>();
    private String currentEventId;

    private SeatWiseGui(SeatWiseApp app) {
        super("SeatWise — Event Ticketing Demo");
        this.app = app;
        buildUi();
        refreshEvents();
        refreshNotifications();
        log("SeatWise GUI ready. Same backend as console: catalog, booking locks, payments, notifications.");
        log("Tip: card ending in 0000 or containing FAIL is declined on purpose.");
    }

    public static void launch(Path databaseFile) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // keep default look and feel
        }
        SeatWiseApp app = SeatWiseApp.open(AppConfig.interactive(databaseFile));
        SwingUtilities.invokeLater(() -> {
            SeatWiseGui gui = new SeatWiseGui(app);
            gui.setVisible(true);
        });
    }

    private void buildUi() {
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                dispose();
                app.close();
            }
        });
        setMinimumSize(new Dimension(1180, 760));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBorder(new EmptyBorder(12, 12, 12, 12));
        root.setBackground(BG);
        root.add(buildHeader(), BorderLayout.NORTH);

        JSplitPane center = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildEventsPanel(), buildSeatPanel());
        center.setResizeWeight(0.28);
        center.setBorder(null);

        JSplitPane main = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, center, buildActionPanel());
        main.setResizeWeight(0.72);
        main.setBorder(null);

        JSplitPane vertical = new JSplitPane(JSplitPane.VERTICAL_SPLIT, main, buildBottomPanel());
        vertical.setResizeWeight(0.72);
        vertical.setBorder(null);

        root.add(vertical, BorderLayout.CENTER);
        setContentPane(root);
        pack();
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel title = new JLabel("SeatWise");
        title.setFont(new Font("SansSerif", Font.BOLD, 28));
        title.setForeground(INK);
        JLabel subtitle = new JLabel("Live demo UI · hold seats · pay · decline · expire · race · notifications");
        subtitle.setFont(new Font("SansSerif", Font.PLAIN, 13));
        subtitle.setForeground(new Color(0x45, 0x55, 0x66));
        JPanel text = new JPanel(new GridLayout(2, 1));
        text.setOpaque(false);
        text.add(title);
        text.add(subtitle);
        header.add(text, BorderLayout.WEST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(actionButton("Refresh", this::refreshAll));
        buttons.add(actionButton("Run full demo script", this::runFullDemoScript));
        buttons.add(actionButton("Race 8 threads", this::runRace));
        header.add(buttons, BorderLayout.EAST);
        return header;
    }

    private JPanel buildEventsPanel() {
        JPanel panel = card("Events");
        eventList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        eventList.setFont(new Font("SansSerif", Font.PLAIN, 13));
        eventList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof Event event) {
                    setText("<html><b>" + event.title() + "</b><br/>"
                            + event.venue().name() + " · " + event.status()
                            + "<br/><span style='color:#667'>" + event.id() + "</span></html>");
                }
                return this;
            }
        });
        eventList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                Event selected = eventList.getSelectedValue();
                if (selected != null) {
                    loadSeatMap(selected);
                }
            }
        });
        panel.add(new JScrollPane(eventList), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildSeatPanel() {
        JPanel panel = card("Seat map  (. available   h held   X booked   blue = selected)");
        seatMapPanel.setLayout(new BorderLayout());
        seatMapPanel.setBackground(PANEL);
        seatSummary.setBorder(new EmptyBorder(0, 0, 8, 0));
        panel.add(seatSummary, BorderLayout.NORTH);
        panel.add(new JScrollPane(seatMapPanel), BorderLayout.CENTER);

        JPanel legend = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        legend.setOpaque(false);
        legend.add(legendSwatch(AVAILABLE, "Available"));
        legend.add(legendSwatch(SELECTED, "Selected"));
        legend.add(legendSwatch(HELD, "Held"));
        legend.add(legendSwatch(BOOKED, "Booked"));
        panel.add(legend, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildActionPanel() {
        JPanel panel = card("Customer & booking");
        panel.setPreferredSize(new Dimension(340, 500));
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1;
        int row = 0;
        row = addField(form, g, row, "Name", nameField);
        row = addField(form, g, row, "Email", emailField);
        row = addField(form, g, row, "Phone", phoneField);
        row = addField(form, g, row, "Booking id", bookingIdField);
        row = addField(form, g, row, "Pay method", methodBox);
        row = addField(form, g, row, "Card / account", cardField);

        g.gridx = 0;
        g.gridy = row;
        g.gridwidth = 2;
        JPanel actions = new JPanel(new GridLayout(0, 1, 6, 6));
        actions.setOpaque(false);
        actions.add(actionButton("1. Hold selected seats", this::holdSelected));
        actions.add(actionButton("2. Pay & confirm hold", this::payConfirm));
        actions.add(actionButton("Decline payment (FAIL-0000)", this::payDeclineDemo));
        actions.add(actionButton("Cancel booking", this::cancelBooking));
        actions.add(actionButton("Lookup bookings by email", this::lookupBookings));
        actions.add(actionButton("Refresh notifications", this::refreshNotifications));
        form.add(actions, g);

        panel.add(form, BorderLayout.NORTH);
        return panel;
    }

    private JPanel buildBottomPanel() {
        JPanel panel = new JPanel(new GridLayout(1, 2, 10, 0));
        panel.setOpaque(false);
        logArea.setEditable(false);
        logArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        notifyArea.setEditable(false);
        notifyArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        panel.add(wrapScroll("Activity log", logArea));
        panel.add(wrapScroll("Notifications (Observer)", notifyArea));
        panel.setPreferredSize(new Dimension(1000, 200));
        return panel;
    }

    private static JPanel wrapScroll(String title, JTextArea area) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(PANEL);
        panel.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(0xD0, 0xD7, 0xDE)), title,
                TitledBorder.LEFT, TitledBorder.TOP, new Font("SansSerif", Font.BOLD, 12), INK));
        panel.add(new JScrollPane(area), BorderLayout.CENTER);
        return panel;
    }

    private static JPanel card(String title) {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(PANEL);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(
                        BorderFactory.createLineBorder(new Color(0xD0, 0xD7, 0xDE)), title,
                        TitledBorder.LEFT, TitledBorder.TOP, new Font("SansSerif", Font.BOLD, 13), INK),
                new EmptyBorder(8, 8, 8, 8)));
        return panel;
    }

    private static JLabel legendSwatch(Color color, String label) {
        JLabel swatch = new JLabel("  " + label + "  ");
        swatch.setOpaque(true);
        swatch.setBackground(color);
        swatch.setForeground(Color.WHITE);
        swatch.setFont(new Font("SansSerif", Font.BOLD, 11));
        return swatch;
    }

    private static int addField(JPanel form, GridBagConstraints g, int row, String label, Component field) {
        g.gridx = 0;
        g.gridy = row;
        g.gridwidth = 1;
        g.weightx = 0;
        form.add(new JLabel(label), g);
        g.gridx = 1;
        g.weightx = 1;
        form.add(field, g);
        return row + 1;
    }

    private JButton actionButton(String text, Runnable action) {
        JButton button = new JButton(text);
        button.addActionListener(e -> runSafely(action));
        return button;
    }

    private void runSafely(Runnable action) {
        try {
            action.run();
        } catch (SeatWiseException ex) {
            log("Error [" + ex.errorCode() + "]: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, ex.getMessage(), "SeatWise · " + ex.errorCode(),
                    JOptionPane.ERROR_MESSAGE);
        } catch (RuntimeException ex) {
            log("Error: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, ex.getMessage(), "SeatWise", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void refreshAll() {
        refreshEvents();
        if (currentEventId != null) {
            app.events().listUpcoming().stream()
                    .filter(event -> event.id().equals(currentEventId))
                    .findFirst()
                    .ifPresent(this::loadSeatMap);
        }
        refreshNotifications();
    }

    private void refreshEvents() {
        eventModel.clear();
        for (Event event : app.events().listUpcoming()) {
            eventModel.addElement(event);
        }
        if (!eventModel.isEmpty() && eventList.getSelectedIndex() < 0) {
            eventList.setSelectedIndex(0);
        }
        log("Loaded " + eventModel.size() + " upcoming event(s).");
    }

    private void loadSeatMap(Event event) {
        currentEventId = event.id();
        selectedSeatIds.clear();
        List<Seat> seats = app.events().seatsOf(event.id());
        Map<String, SeatStatus> statuses = app.inventory().snapshot(event.id());
        Map<String, List<Seat>> bySection = new LinkedHashMap<>();
        List<Seat> sorted = new ArrayList<>(seats);
        sorted.sort(Comparator.comparing(Seat::section).thenComparing(Seat::row).thenComparingInt(Seat::number));
        for (Seat seat : sorted) {
            bySection.computeIfAbsent(seat.section(), key -> new ArrayList<>()).add(seat);
        }

        JPanel map = new JPanel();
        map.setLayout(new GridBagLayout());
        map.setBackground(PANEL);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.anchor = GridBagConstraints.WEST;
        int sectionRow = 0;
        for (Map.Entry<String, List<Seat>> entry : bySection.entrySet()) {
            g.gridx = 0;
            g.gridy = sectionRow++;
            g.gridwidth = 1;
            JLabel sectionLabel = new JLabel("Section " + entry.getKey());
            sectionLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
            map.add(sectionLabel, g);

            Map<String, List<Seat>> byRow = new LinkedHashMap<>();
            for (Seat seat : entry.getValue()) {
                byRow.computeIfAbsent(seat.row(), key -> new ArrayList<>()).add(seat);
            }
            for (Map.Entry<String, List<Seat>> rowEntry : byRow.entrySet()) {
                JPanel rowPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
                rowPanel.setOpaque(false);
                rowPanel.add(new JLabel(rowEntry.getKey() + " |"));
                for (Seat seat : rowEntry.getValue()) {
                    rowPanel.add(seatButton(seat, statuses.getOrDefault(seat.id(), SeatStatus.AVAILABLE)));
                }
                g.gridy = sectionRow++;
                map.add(rowPanel, g);
            }
        }

        seatMapPanel.removeAll();
        seatMapPanel.add(map, BorderLayout.NORTH);
        seatMapPanel.revalidate();
        seatMapPanel.repaint();
        seatSummary.setText(event.title() + " · " + event.id() + " · counts "
                + app.inventory().counts(event.id()));
        log("Seat map loaded for " + event.title());
    }

    private JButton seatButton(Seat seat, SeatStatus status) {
        JButton button = new JButton(seat.row() + seat.number());
        button.setMargin(new Insets(4, 6, 4, 6));
        button.setFocusPainted(false);
        button.setForeground(Color.WHITE);
        button.setToolTipText(seat.label() + " · " + seat.tier() + " · " + status);
        styleSeatButton(button, seat.id(), status);
        if (status == SeatStatus.AVAILABLE) {
            button.addActionListener(e -> {
                if (selectedSeatIds.contains(seat.id())) {
                    selectedSeatIds.remove(seat.id());
                } else {
                    selectedSeatIds.add(seat.id());
                }
                styleSeatButton(button, seat.id(), status);
                seatSummary.setText("Selected " + selectedSeatIds.size() + " seat(s): "
                        + String.join(", ", selectedLabels()));
            });
        } else {
            button.setEnabled(false);
        }
        return button;
    }

    private void styleSeatButton(JButton button, String seatId, SeatStatus status) {
        if (selectedSeatIds.contains(seatId)) {
            button.setBackground(SELECTED);
        } else if (status == SeatStatus.AVAILABLE) {
            button.setBackground(AVAILABLE);
        } else if (status == SeatStatus.HELD) {
            button.setBackground(HELD);
        } else {
            button.setBackground(BOOKED);
        }
    }

    private List<String> selectedLabels() {
        List<String> labels = new ArrayList<>();
        for (String id : selectedSeatIds) {
            int colon = id.indexOf(':');
            labels.add(colon >= 0 ? id.substring(colon + 1) : id);
        }
        return labels;
    }

    private Customer customerFromForm() {
        String phone = phoneField.getText().trim();
        if (phone.isEmpty()) {
            return new Customer(nameField.getText().trim(), emailField.getText().trim());
        }
        return new Customer(nameField.getText().trim(), emailField.getText().trim(), phone);
    }

    private void holdSelected() {
        Event event = requireEvent();
        if (selectedSeatIds.isEmpty()) {
            throw new SeatWiseException("UI", "Select one or more available seats on the map first");
        }
        List<String> seats = new ArrayList<>(selectedSeatIds);
        Money quote = app.checkout().quote(event.id(), seats);
        Booking held = app.checkout().hold(event.id(), customerFromForm(), seats);
        bookingIdField.setText(held.id());
        selectedSeatIds.clear();
        loadSeatMap(event);
        refreshNotifications();
        log("HELD " + held.id() + " · " + seats.size() + " seat(s) · total " + held.totalAmount()
                + " · quote was " + quote + " · expires " + held.expiresAt().orElse(null));
        JOptionPane.showMessageDialog(this,
                "Hold created: " + held.id() + "\nTotal: " + held.totalAmount()
                        + "\nUse Pay & confirm next.",
                "Hold OK", JOptionPane.INFORMATION_MESSAGE);
    }

    private void payConfirm() {
        String bookingId = bookingIdField.getText().trim();
        if (bookingId.isEmpty()) {
            throw new SeatWiseException("UI", "Enter a booking id (or hold seats first)");
        }
        PaymentMethod method = (PaymentMethod) methodBox.getSelectedItem();
        Booking confirmed = app.checkout().payAndConfirm(bookingId, method, cardField.getText().trim());
        refreshAll();
        log("CONFIRMED " + confirmed.id() + " payment=" + confirmed.paymentId().orElse("")
                + " status=" + confirmed.status());
        JOptionPane.showMessageDialog(this, "Booking confirmed: " + confirmed.id(),
                "Payment OK", JOptionPane.INFORMATION_MESSAGE);
    }

    private void payDeclineDemo() {
        Event event = requireEvent();
        String seatId = firstAvailableSeat(event.id());
        Customer customer = new Customer("Bilal Ahmed", "bilal@example.com");
        Booking held = app.checkout().hold(event.id(), customer, List.of(seatId));
        bookingIdField.setText(held.id());
        log("Demo decline: held " + held.id() + " on " + seatId);
        try {
            app.checkout().payAndConfirm(held.id(), PaymentMethod.CARD, "FAIL-0000");
            throw new IllegalStateException("expected payment failure");
        } catch (PaymentFailedException ex) {
            refreshAll();
            log("PAYMENT FAILED as expected: " + ex.getMessage());
            log("Seat now " + app.inventory().statusOf(event.id(), seatId));
            JOptionPane.showMessageDialog(this,
                    "Payment declined and hold rolled back.\nSeat is AVAILABLE again.",
                    "Decline path", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void cancelBooking() {
        String bookingId = bookingIdField.getText().trim();
        if (bookingId.isEmpty()) {
            throw new SeatWiseException("UI", "Enter a booking id to cancel");
        }
        Booking cancelled = app.bookings().cancel(bookingId, "customer request");
        refreshAll();
        log("Cancelled " + cancelled.id() + " status=" + cancelled.status());
    }

    private void lookupBookings() {
        String email = emailField.getText().trim();
        List<Booking> found = app.bookings().findByCustomerEmail(email);
        if (found.isEmpty()) {
            log("No bookings for " + email);
            JOptionPane.showMessageDialog(this, "No bookings for " + email);
            return;
        }
        StringBuilder body = new StringBuilder();
        for (Booking booking : found) {
            body.append(booking).append('\n');
            log("Booking " + booking);
        }
        bookingIdField.setText(found.get(0).id());
        JOptionPane.showMessageDialog(this, body.toString(), "Bookings for " + email,
                JOptionPane.INFORMATION_MESSAGE);
    }

    private void refreshNotifications() {
        notifyArea.setText("");
        List<Notification> notes = app.notifications().all();
        for (Notification note : notes) {
            notifyArea.append(note + "\n");
        }
        if (notes.isEmpty()) {
            notifyArea.setText("(no notifications yet)\n");
        }
    }

    private void runRace() {
        Event event = requireEvent();
        String contested = firstAvailableSeat(event.id());
        log("Starting 8-thread race for " + contested + " ...");
        SwingWorker<String, Void> worker = new SwingWorker<>() {
            @Override
            protected String doInBackground() {
                AtomicInteger wins = new AtomicInteger();
                AtomicInteger losses = new AtomicInteger();
                CountDownLatch start = new CountDownLatch(1);
                CountDownLatch done = new CountDownLatch(RACE_THREADS);
                ExecutorService pool = Executors.newFixedThreadPool(RACE_THREADS);
                for (int i = 0; i < RACE_THREADS; i++) {
                    int racer = i;
                    pool.execute(() -> {
                        awaitQuiet(start);
                        Customer customer = new Customer("Racer " + racer, "racer" + racer + "@example.com");
                        try {
                            app.checkout().hold(event.id(), customer, List.of(contested));
                            wins.incrementAndGet();
                        } catch (SeatUnavailableException ex) {
                            losses.incrementAndGet();
                        } finally {
                            done.countDown();
                        }
                    });
                }
                start.countDown();
                awaitQuiet(done);
                pool.shutdownNow();
                return "RACE winners=" + wins.get() + " losers=" + losses.get()
                        + "  (hold attempts=" + app.inventory().holdAttempts()
                        + " conflicts=" + app.inventory().holdConflicts() + ")";
            }

            @Override
            protected void done() {
                try {
                    String result = get();
                    refreshAll();
                    log(result);
                    JOptionPane.showMessageDialog(SeatWiseGui.this, result, "Concurrency demo",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    log("Race failed: " + ex.getMessage());
                }
            }
        };
        worker.execute();
    }

    private void runFullDemoScript() {
        log("Launching full scripted demo in a fresh temp DB (happy path, decline, expiry, race)...");
        SwingWorker<String, String> worker = new SwingWorker<>() {
            @Override
            protected String doInBackground() {
                Path db = Path.of("data", "seatwise-gui-demo.db");
                try {
                    java.nio.file.Files.deleteIfExists(db);
                } catch (Exception ignored) {
                    // continue; DemoRunner will overwrite/create
                }
                java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
                java.io.PrintStream original = System.out;
                try {
                    System.setOut(new java.io.PrintStream(buffer));
                    DemoRunner.run(db);
                } finally {
                    System.setOut(original);
                }
                return buffer.toString();
            }

            @Override
            protected void done() {
                try {
                    String output = get();
                    for (String line : output.split("\\R")) {
                        if (!line.isBlank()) {
                            log(line);
                        }
                    }
                    refreshAll();
                    JOptionPane.showMessageDialog(SeatWiseGui.this,
                            summarizeDemo(output),
                            "Full demo complete",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    log("Full demo failed: " + ex.getMessage());
                    JOptionPane.showMessageDialog(SeatWiseGui.this, ex.getMessage(), "Demo failed",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    private static String summarizeDemo(String output) {
        StringBuilder summary = new StringBuilder();
        for (String key : List.of("CONFIRMED", "PAYMENT FAILED", "EXPIRED", "RACE winners=")) {
            for (String line : output.split("\\R")) {
                if (line.contains(key)) {
                    summary.append("• ").append(line.trim()).append('\n');
                    break;
                }
            }
        }
        if (summary.length() == 0) {
            return "Demo finished. See activity log for details.";
        }
        return summary.toString();
    }

    private Event requireEvent() {
        Event event = eventList.getSelectedValue();
        if (event == null) {
            throw new SeatWiseException("UI", "Select an event first");
        }
        return event;
    }

    private String firstAvailableSeat(String eventId) {
        Map<String, SeatStatus> statuses = app.inventory().snapshot(eventId);
        for (Seat seat : app.events().seatsOf(eventId)) {
            if (statuses.getOrDefault(seat.id(), SeatStatus.AVAILABLE) == SeatStatus.AVAILABLE) {
                return seat.id();
            }
        }
        throw new SeatWiseException("UI", "No available seats left on this event");
    }

    private void log(String message) {
        logArea.append(message + "\n");
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private static void awaitQuiet(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timed out");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }
}
