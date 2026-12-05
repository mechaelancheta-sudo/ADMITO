package admito;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Swing control panel for Admito.
 * Javalin stays the web server. This window only (1) starts/stops it and (2) shows live data, read-only.
 * All writes (billing, payments, check-in...) still go through the web routes, so the rules in Main
 * (CSRF, roles, activity log, bill sync) stay in one place.
 * This file depends only on Db, never on Javalin.
 */
public class AdmitoGui {

    /** What the window needs from the web server. Main implements this. */
    public interface Server {
        boolean isRunning();
        void start() throws Exception;
        void stop();
        int port();
        /** First entry is localhost; the rest are addresses other devices on the network can use. */
        List<String> urls();
    }

    private interface Task { void run() throws Exception; }

    // Same palette as the web pages.
    private static final Color BLUE = new Color(0x0b5c7a), GRAY = new Color(0x6c7a86),
            RED = new Color(0xb83232), AMBER = new Color(0xb36b00), BORDER = new Color(0xd5dde3);

    // ---------- console capture (everything printed by Main / Javalin also appears in the Console tab) ----------
    private static final StringBuilder CONSOLE = new StringBuilder();
    private static final int CONSOLE_MAX = 200_000;
    private static JTextArea consoleArea;   // guarded by CONSOLE

    /** Call once, before the server starts, so early messages are kept. Output still goes to the real console too. */
    public static void installConsole() {
        System.setOut(tee(System.out));
        System.setErr(tee(System.err));
    }

    private static PrintStream tee(PrintStream orig) {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        OutputStream o = new OutputStream() {
            @Override public synchronized void write(int b) { orig.write(b); line.write(b); if (b == '\n') drain(); }
            @Override public synchronized void write(byte[] b, int off, int len) {
                orig.write(b, off, len);
                line.write(b, off, len);
                for (int i = off; i < off + len; i++) if (b[i] == '\n') { drain(); break; }
            }
            @Override public synchronized void flush() { orig.flush(); drain(); }
            private void drain() { if (line.size() > 0) { append(line.toString(StandardCharsets.UTF_8)); line.reset(); } }
        };
        return new PrintStream(o, true, StandardCharsets.UTF_8);
    }

    private static void append(String s) {
        synchronized (CONSOLE) {
            CONSOLE.append(s);
            if (CONSOLE.length() > CONSOLE_MAX) CONSOLE.delete(0, CONSOLE.length() - CONSOLE_MAX / 2);
            JTextArea a = consoleArea;
            if (a != null) SwingUtilities.invokeLater(() -> {
                a.append(s);
                if (a.getDocument().getLength() > CONSOLE_MAX) a.replaceRange("", 0, CONSOLE_MAX / 2);
                a.setCaretPosition(a.getDocument().getLength());
            });
        }
    }

    // ---------- entry points ----------
    /** Opens the window. Safe to call from any thread. */
    /** True on a server with no screen (cloud host, Docker) or when ADMITO_HEADLESS=true: the desktop window is skipped. */
    public static boolean headless() {
        String v = System.getenv("ADMITO_HEADLESS");
        return java.awt.GraphicsEnvironment.isHeadless() || (v != null && v.equalsIgnoreCase("true"));
    }

    public static void launch(Server srv) {
        if (headless()) {
            System.out.println("Admito is running in headless mode (no desktop window). Port: " + srv.port());
            return;
        }
        SwingUtilities.invokeLater(() -> {
            lookAndFeel();
            new AdmitoGui(srv).show();
        });
    }

    /** Shown instead of the window when startup fails (e.g. MySQL is down). Exits afterwards. */
    public static void startupFailed(String why) {
        if (headless()) {
            System.err.println("Admito could not start: " + why);
            System.exit(1);
        }
        try {
            SwingUtilities.invokeAndWait(() -> {
                lookAndFeel();
                JOptionPane.showMessageDialog(null, "Admito could not start.\n\n" + why
                        + "\n\nCommon causes: MySQL is not running, the DB_URL / DB_USER / DB_PASS settings are wrong, or the web port is already in use.",
                        "Admito", JOptionPane.ERROR_MESSAGE);
            });
        } catch (Exception ignored) {}
        System.exit(1);
    }

    private static void lookAndFeel() {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) {}
    }

    // ---------- window ----------
    private final Server srv;
    private final JFrame frame = new JFrame("Admito");
    private final JTabbedPane tabs = new JTabbedPane();
    private final JLabel status = new JLabel();
    private final JButton startBtn = new JButton("Start server"), stopBtn = new JButton("Stop server"), restartBtn = new JButton("Restart");
    private final JPanel urlPanel = new JPanel();
    private final JLabel waiting = new JLabel("-"), attended = new JLabel("-"), ready = new JLabel("-"), pending = new JLabel("-");
    private final DefaultTableModel visitsModel = model(true, "Visit", "Patient", "Reason", "Status", "Checked in");
    private final DefaultTableModel logsModel = model(false, "Time", "Account", "Action", "Details");
    private final JTable visitsTable = table(visitsModel, true, 60, 180, 260, 140, 120);
    private final JCheckBox auto = new JCheckBox("Refresh every 5 seconds", true);
    private final JLabel dbStatus = new JLabel(" ");
    private final javax.swing.Timer timer;
    private boolean liveBusy, logsBusy;   // EDT only: skip a refresh while the previous one is still running

    private AdmitoGui(Server srv) {
        this.srv = srv;
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent e) { confirmExit(); } });
        frame.add(header(), BorderLayout.NORTH);
        tabs.addTab("Server", serverTab());
        tabs.addTab("Live visits", visitsTab());
        tabs.addTab("Activity log", logsTab());
        tabs.addTab("Console", consoleTab());
        tabs.addChangeListener(e -> { if (tabs.getSelectedIndex() == 2) loadLogs(); });
        frame.add(tabs, BorderLayout.CENTER);
        frame.setSize(940, 620);
        frame.setLocationRelativeTo(null);
        timer = new javax.swing.Timer(5000, e -> { if (auto.isSelected()) tick(); });
    }

    private void show() {
        refreshServer();
        frame.setVisible(true);
        tick();
        timer.start();
    }

    private JComponent header() {
        JPanel h = new JPanel(new BorderLayout());
        h.setBackground(BLUE);
        h.setBorder(pad(12));
        JLabel name = new JLabel("Admito");
        name.setForeground(Color.WHITE);
        name.setFont(name.getFont().deriveFont(Font.BOLD, 18f));
        status.setForeground(Color.WHITE);
        h.add(name, BorderLayout.WEST);
        h.add(status, BorderLayout.EAST);
        return h;
    }

    // ---------- Server tab ----------
    private JComponent serverTab() {
        JPanel p = new JPanel(new BorderLayout(0, 16));
        p.setBorder(pad(16));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(startBtn); buttons.add(stopBtn); buttons.add(restartBtn);
        startBtn.addActionListener(e -> runServer("Starting...", srv::start));
        stopBtn.addActionListener(e -> { if (confirmStop("Stop the server?")) runServer("Stopping...", srv::stop); });
        restartBtn.addActionListener(e -> { if (confirmStop("Restart the server?")) runServer("Restarting...", () -> { srv.stop(); srv.start(); }); });
        urlPanel.setLayout(new BoxLayout(urlPanel, BoxLayout.Y_AXIS));
        p.add(buttons, BorderLayout.NORTH);
        p.add(urlPanel, BorderLayout.CENTER);
        return p;
    }

    private boolean confirmStop(String question) {
        return JOptionPane.showConfirmDialog(frame, question + "\nEveryone using Admito in a browser will be disconnected and will need to log in again.",
                "Admito", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.OK_OPTION;
    }

    private void refreshServer() {
        boolean on = srv.isRunning();
        startBtn.setEnabled(!on); stopBtn.setEnabled(on); restartBtn.setEnabled(on);
        status.setText(on ? "<html><span style='color:#7be3a0'>&#9679;</span> Running on port " + srv.port() + "</html>"
                          : "<html><span style='color:#ff9b9b'>&#9679;</span> Stopped</html>");
        urlPanel.removeAll();
        if (on) {
            List<String> urls = srv.urls();
            urlPanel.add(heading("This computer"));
            urlPanel.add(urlRow(urls.get(0)));
            urlPanel.add(Box.createVerticalStrut(12));
            urlPanel.add(heading("Other devices on the same Wi-Fi / network (try the first one; the rest are alternatives)"));
            if (urls.size() > 1) {
                for (String u : urls.subList(1, urls.size())) {
                    String ip = u.replaceFirst("^http://", "").replaceFirst(":\\d+/ui/?$", "");
                    JComponent row = urlRow(u);
                    JLabel tag = new JLabel("  " + LanAddress.adapterOf(ip) + (LanAddress.looksVirtual(ip) ? "  (probably virtual/VPN)" : ""));
                    tag.setForeground(LanAddress.looksVirtual(ip) ? AMBER : GRAY);
                    ((JPanel) row).add(tag);
                    urlPanel.add(row);
                }
            } else {
                urlPanel.add(left(new JLabel("No network address found. Connect to Wi-Fi or Ethernet, or type one below.")));
            }
            urlPanel.add(Box.createVerticalStrut(12));
            JPanel manual = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
            JTextField ipField = new JTextField(LanAddress.manual, 14);
            JButton use = new JButton("Use this address"), fw = new JButton("Allow through firewall");
            use.addActionListener(e -> { LanAddress.manual = ipField.getText().trim(); refreshServer(); });
            fw.addActionListener(e -> {
                boolean ok = LanAddress.openFirewall(srv.port());
                dbStatus.setForeground(GRAY);
                dbStatus.setText(ok ? "Approve the Windows permission prompt, then try the phone again." : "Could not open the firewall automatically (Windows only).");
            });
            manual.add(new JLabel("Wrong address? Type this PC's IP (run ipconfig):"));
            manual.add(ipField); manual.add(use); manual.add(fw);
            urlPanel.add(left(manual));
        } else {
            urlPanel.add(left(new JLabel("The server is stopped. Press Start server to bring Admito back online.")));
        }
        urlPanel.revalidate();
        urlPanel.repaint();
    }

    private JComponent heading(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(GRAY);
        l.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
        return left(l);
    }

    private JComponent urlRow(String url) {
        JPanel r = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        JLabel l = new JLabel(url);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 15f));
        JButton open = new JButton("Open"), copy = new JButton("Copy");
        open.addActionListener(e -> browse(url));
        copy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(url), null);
            dbStatus.setForeground(GRAY);
            dbStatus.setText("Copied " + url);
        });
        r.add(l); r.add(open); r.add(copy);
        return left(r);
    }

    private static JComponent left(JComponent c) { c.setAlignmentX(Component.LEFT_ALIGNMENT); return c; }

    /** Runs a start/stop on a background thread so the window never freezes. */
    private void runServer(String busy, Task task) {
        startBtn.setEnabled(false); stopBtn.setEnabled(false); restartBtn.setEnabled(false);
        status.setText(busy);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception { task.run(); return null; }
            @Override protected void done() {
                try { get(); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                catch (ExecutionException ex) {
                    Throwable c = ex.getCause() == null ? ex : ex.getCause();
                    JOptionPane.showMessageDialog(frame, "The server action failed:\n" + c.getMessage(), "Admito", JOptionPane.ERROR_MESSAGE);
                }
                refreshServer();
            }
        }.execute();
    }

    // ---------- Live visits tab ----------
    private JComponent visitsTab() {
        JPanel p = new JPanel(new BorderLayout(0, 12));
        p.setBorder(pad(16));
        JPanel stats = new JPanel(new GridLayout(1, 4, 12, 0));
        stats.add(stat("Waiting", waiting));
        stats.add(stat("Being attended", attended));
        stats.add(stat("Ready for discharge", ready));
        stats.add(stat("Pending payments", pending));
        visitsTable.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) openSelectedVisit(); }
        });
        JButton refresh = new JButton("Refresh now"), open = new JButton("Open in browser");
        refresh.addActionListener(e -> tick());
        open.addActionListener(e -> openSelectedVisit());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        bar.add(refresh); bar.add(open); bar.add(auto); bar.add(dbStatus);
        p.add(stats, BorderLayout.NORTH);
        p.add(new JScrollPane(visitsTable), BorderLayout.CENTER);
        p.add(bar, BorderLayout.SOUTH);
        return p;
    }

    private JPanel stat(String title, JLabel value) {
        JPanel c = new JPanel(new BorderLayout(0, 4));
        c.setBackground(Color.WHITE);
        c.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), pad(12)));
        JLabel t = new JLabel(title);
        t.setForeground(GRAY);
        value.setFont(value.getFont().deriveFont(Font.BOLD, 26f));
        value.setForeground(BLUE);
        c.add(t, BorderLayout.NORTH);
        c.add(value, BorderLayout.CENTER);
        return c;
    }

    private void openSelectedVisit() {
        int r = visitsTable.getSelectedRow();
        if (r < 0) { JOptionPane.showMessageDialog(frame, "Select a visit first."); return; }
        if (!srv.isRunning()) { JOptionPane.showMessageDialog(frame, "The server is stopped. Start it first."); return; }
        browse(srv.urls().get(0).replaceFirst("/ui/?$", "") + "/visit/" + visitsTable.getValueAt(r, 0));
    }

    private record Live(List<Object[]> rows, int waiting, int attended, int ready, int pending) {}

    private void tick() {
        loadLive();
        if (tabs.getSelectedIndex() == 2) loadLogs();
    }

    private void loadLive() {
        if (liveBusy) return;
        liveBusy = true;
        new SwingWorker<Live, Void>() {
            @Override protected Live doInBackground() {
                List<Object[]> rows = new ArrayList<>();
                int w = 0, a = 0, d = 0;
                for (Map<String, Object> v : Db.rows("SELECT v.visit_id, v.status, v.check_in_time, v.reason_for_visit, p.first_name, p.last_name "
                        + "FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE v.status<>'CHECKED_OUT' ORDER BY v.check_in_time")) {
                    String st = String.valueOf(v.get("status"));
                    if (st.equals("WAITING")) w++; else if (st.equals("BEING_ATTENDED")) a++; else if (st.equals("READY_FOR_DISCHARGE")) d++;
                    rows.add(new Object[]{((Number) v.get("visit_id")).longValue(), v.get("first_name") + " " + v.get("last_name"),
                            v.get("reason_for_visit"), st.replace('_', ' '), dt(v.get("check_in_time"))});
                }
                int p = ((Number) Db.row("SELECT COUNT(*) n FROM payments WHERE payment_status='PENDING'").get("n")).intValue();
                return new Live(rows, w, a, d, p);
            }
            @Override protected void done() {
                liveBusy = false;
                try {
                    Live l = get();
                    Object keep = visitsTable.getSelectedRow() < 0 ? null : visitsTable.getValueAt(visitsTable.getSelectedRow(), 0);
                    visitsModel.setRowCount(0);
                    for (Object[] r : l.rows()) visitsModel.addRow(r);
                    if (keep != null) for (int i = 0; i < visitsTable.getRowCount(); i++)
                        if (keep.equals(visitsTable.getValueAt(i, 0))) { visitsTable.setRowSelectionInterval(i, i); break; }
                    waiting.setText(String.valueOf(l.waiting()));
                    attended.setText(String.valueOf(l.attended()));
                    ready.setText(String.valueOf(l.ready()));
                    pending.setText(String.valueOf(l.pending()));
                    pending.setForeground(l.pending() > 0 ? AMBER : BLUE);
                    frame.setTitle(l.pending() > 0 ? "Admito - " + l.pending() + " pending payment" + (l.pending() == 1 ? "" : "s") : "Admito");
                    dbStatus.setForeground(GRAY);
                    dbStatus.setText("Updated " + LocalTime.now().withNano(0));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    dbStatus.setForeground(RED);
                    dbStatus.setText("Database unavailable: " + Db.friendly(ex.getCause()));
                }
            }
        }.execute();
    }

    // ---------- Activity log tab ----------
    private JComponent logsTab() {
        JPanel p = new JPanel(new BorderLayout(0, 12));
        p.setBorder(pad(16));
        JButton refresh = new JButton("Refresh now");
        refresh.addActionListener(e -> loadLogs());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        bar.add(refresh);
        bar.add(new JLabel("Latest 300 entries, newest first"));
        p.add(bar, BorderLayout.NORTH);
        p.add(new JScrollPane(table(logsModel, false, 120, 120, 140, 460)), BorderLayout.CENTER);
        return p;
    }

    private void loadLogs() {
        if (logsBusy) return;
        logsBusy = true;
        new SwingWorker<List<Object[]>, Void>() {
            @Override protected List<Object[]> doInBackground() {
                List<Object[]> rows = new ArrayList<>();
                for (Map<String, Object> l : Db.rows("SELECT l.log_time, a.username, l.action_type, l.description FROM activity_logs l "
                        + "JOIN accounts a ON a.account_id=l.account_id ORDER BY l.log_id DESC LIMIT 300"))
                    rows.add(new Object[]{dt(l.get("log_time")), l.get("username"), l.get("action_type"), l.get("description")});
                return rows;
            }
            @Override protected void done() {
                logsBusy = false;
                try {
                    logsModel.setRowCount(0);
                    for (Object[] r : get()) logsModel.addRow(r);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    dbStatus.setForeground(RED);
                    dbStatus.setText("Database unavailable: " + Db.friendly(ex.getCause()));
                }
            }
        }.execute();
    }

    // ---------- Console tab ----------
    private JComponent consoleTab() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        synchronized (CONSOLE) {   // load what was printed before the window existed, then keep appending
            area.setText(CONSOLE.toString());
            area.setCaretPosition(area.getDocument().getLength());
            consoleArea = area;
        }
        JButton clear = new JButton("Clear");
        clear.addActionListener(e -> { synchronized (CONSOLE) { CONSOLE.setLength(0); area.setText(""); } });
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        bar.add(clear);
        JPanel p = new JPanel(new BorderLayout(0, 12));
        p.setBorder(pad(16));
        p.add(bar, BorderLayout.NORTH);
        p.add(new JScrollPane(area), BorderLayout.CENTER);
        return p;
    }

    // ---------- shared helpers ----------
    private void confirmExit() {
        String q = srv.isRunning() ? "Stop the Admito server and exit?\nEveryone using Admito in a browser will be disconnected." : "Exit Admito?";
        if (JOptionPane.showConfirmDialog(frame, q, "Admito", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) != JOptionPane.OK_OPTION) return;
        frame.setVisible(false);
        new Thread(() -> { try { srv.stop(); } finally { System.exit(0); } }).start();
    }

    private void browse(String url) {
        new Thread(() -> {
            try {
                if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) throw new UnsupportedOperationException();
                Desktop.getDesktop().browse(URI.create(url));
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(frame, "Could not open a browser. Open this address yourself:\n" + url));
            }
        }).start();
    }

    private static String dt(Object o) { return o == null ? "-" : o.toString().substring(0, Math.min(16, o.toString().length())); }

    private static javax.swing.border.Border pad(int n) { return BorderFactory.createEmptyBorder(n, n, n, n); }

    private static DefaultTableModel model(boolean numericFirst, String... cols) {
        return new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
            @Override public Class<?> getColumnClass(int c) { return numericFirst && c == 0 ? Long.class : Object.class; }
        };
    }

    private static JTable table(DefaultTableModel m, boolean sortable, int... widths) {
        JTable t = new JTable(m);
        t.setRowHeight(26);
        t.setFillsViewportHeight(true);
        t.setAutoCreateRowSorter(sortable);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.getTableHeader().setReorderingAllowed(false);
        for (int i = 0; i < widths.length; i++) t.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        return t;
    }
}
